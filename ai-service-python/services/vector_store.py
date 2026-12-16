"""向量库: TF-IDF(char n-gram) + SVD 稠密向量, FAISS 内积检索, 无 FAISS 时降级 numpy。

增量与并发:
- 服务启动时拟合一次 TF-IDF / SVD 与基础索引;
- add_notice 只对新文本做一次向量化, 并增量写入矩阵与索引, 不再全量重算 embedding;
- 更新同一 noticeId 时原地替换对应行, 索引 id 保持不变;
- 全程 RLock 保护, 持久化采用临时文件 + 原子替换。
"""
import json
import os
import threading

import numpy as np
from sklearn.decomposition import TruncatedSVD
from sklearn.feature_extraction.text import TfidfVectorizer
from sklearn.preprocessing import normalize

import config

try:
    import faiss
    HAS_FAISS = True
except Exception:
    HAS_FAISS = False

STATE_PATH = os.path.join(config.DATA_DIR, "vector_index.json")


class VectorStore:
    def __init__(self, dataset_texts, dataset_labels):
        self.dataset_texts = list(dataset_texts)
        self.dataset_labels = list(dataset_labels)
        self._lock = threading.RLock()
        self.notice_entries = []           # [{id, text, label}]
        self._notice_vectors = np.zeros((0, config.EMBED_DIM), dtype=np.float32)
        self.vectors = None                # 数据集向量 + 公告向量
        self.index = None
        self._fit()

    # ---------- 训练向量空间(仅在启动时执行一次) ----------
    def _fit(self):
        self.vectorizer = TfidfVectorizer(analyzer="char", ngram_range=(1, 3), max_features=8000)
        tfidf = self.vectorizer.fit_transform(self.dataset_texts)
        n_comp = min(config.EMBED_DIM, tfidf.shape[0] - 1, tfidf.shape[1] - 1)
        self.svd = TruncatedSVD(n_components=max(n_comp, 2), random_state=42)
        self.dataset_vectors = normalize(self.svd.fit_transform(tfidf)).astype(np.float32)
        with self._lock:
            self._load_notice_entries()
            self._rebuild_all()

    def _load_notice_entries(self):
        if not os.path.exists(STATE_PATH):
            return
        try:
            with open(STATE_PATH, "r", encoding="utf-8") as f:
                entries = json.load(f)
            self.notice_entries = [e for e in entries if e.get("text")]
        except Exception as e:
            print(f"[vector] 索引文件读取失败, 忽略: {e}")
            self.notice_entries = []

    def _rebuild_all(self):
        """启动时一次性建库(公告数量有限), 运行期不再走这条路径。"""
        if self.notice_entries:
            self._notice_vectors = self.embed_batch([e["text"] for e in self.notice_entries])
        else:
            self._notice_vectors = np.zeros((0, self.dataset_vectors.shape[1]), dtype=np.float32)
        self.vectors = np.vstack([self.dataset_vectors, self._notice_vectors]).astype(np.float32)
        self.index = None
        if HAS_FAISS:
            try:
                self.index = faiss.IndexIDMap(faiss.IndexFlatIP(self.vectors.shape[1]))
                # id 即向量在矩阵中的行号: 数据集 0..n-1, 公告 n..n+m-1
                self.index.add_with_ids(self.vectors, np.arange(len(self.vectors), dtype=np.int64))
            except Exception as e:
                print(f"[vector] FAISS 建索引失败, 降级 numpy 检索: {e}")
                self.index = None

    def _persist(self):
        """原子写盘, 避免进程中断留下半截 JSON。"""
        tmp = STATE_PATH + ".tmp"
        try:
            with open(tmp, "w", encoding="utf-8") as f:
                json.dump(self.notice_entries, f, ensure_ascii=False)
            os.replace(tmp, STATE_PATH)
        except Exception as e:
            print(f"[vector] 持久化失败: {e}")

    # ---------- 向量化 ----------
    def embed(self, text: str):
        tfidf = self.vectorizer.transform([text or ""])
        vec = normalize(self.svd.transform(tfidf)).astype(np.float32)
        return vec[0]

    def embed_batch(self, texts):
        tfidf = self.vectorizer.transform(texts)
        return normalize(self.svd.transform(tfidf)).astype(np.float32)

    # ---------- 索引 ----------
    def _add_to_index(self, row_id, vector):
        if not (HAS_FAISS and self.index is not None):
            return
        try:
            self.index.add_with_ids(vector.reshape(1, -1).astype(np.float32),
                                    np.array([row_id], dtype=np.int64))
        except Exception as e:
            print(f"[vector] FAISS 增量写入失败, 降级 numpy 检索: {e}")
            self.index = None

    def _replace_in_index(self, row_id, vector):
        if not (HAS_FAISS and self.index is not None):
            return
        try:
            self.index.remove_ids(np.array([row_id], dtype=np.int64))
            self.index.add_with_ids(vector.reshape(1, -1).astype(np.float32),
                                    np.array([row_id], dtype=np.int64))
        except Exception as e:
            print(f"[vector] FAISS 更新失败, 降级 numpy 检索: {e}")
            self.index = None

    def add_notice(self, notice_id, text, label=""):
        """新增或更新公告向量(增量: 仅对本次文本做一次向量化)。"""
        with self._lock:
            vec = self.embed(text)
            pos = next((i for i, e in enumerate(self.notice_entries)
                        if int(e["id"]) == int(notice_id)), None)
            entry = {"id": int(notice_id), "text": text, "label": label}
            if pos is None:
                pos = len(self.notice_entries)
                self.notice_entries.append(entry)
                self._notice_vectors = np.vstack([self._notice_vectors, vec.reshape(1, -1)])
                self.vectors = np.vstack([self.vectors, vec.reshape(1, -1)])
                self._add_to_index(len(self.dataset_texts) + pos, vec)
            else:
                self.notice_entries[pos] = entry
                self._notice_vectors[pos] = vec
                self.vectors[len(self.dataset_texts) + pos] = vec
                self._replace_in_index(len(self.dataset_texts) + pos, vec)
            self._persist()
            return True

    # ---------- 检索 ----------
    def _search_vectors(self, qvec, top_k):
        qvec = qvec.reshape(1, -1).astype(np.float32)
        if HAS_FAISS and self.index is not None:
            scores, idxs = self.index.search(qvec, min(top_k, len(self.vectors)))
            return list(zip(idxs[0].tolist(), scores[0].tolist()))
        sims = (self.vectors @ qvec[0])
        order = np.argsort(-sims)[:top_k]
        return [(int(i), float(sims[i])) for i in order]

    def _entry_by_index(self, idx):
        n_ds = len(self.dataset_texts)
        if idx < n_ds:
            return {"id": f"ds-{idx}", "text": self.dataset_texts[idx],
                    "label": self.dataset_labels[idx], "dataset": True}
        e = self.notice_entries[idx - n_ds]
        return {"id": e["id"], "text": e["text"], "label": e.get("label", ""), "dataset": False}

    def search(self, query, top_k=5, only_notice=True):
        with self._lock:
            q = self.embed(query)
            raw = self._search_vectors(q, top_k * 3 if only_notice else top_k)
            results = []
            for idx, score in raw:
                if idx < 0:
                    continue
                item = self._entry_by_index(int(idx))
                if only_notice and item["dataset"]:
                    continue
                item["score"] = round(float(score), 4)
                results.append(item)
                if len(results) >= top_k:
                    break
            return results

    def max_similarity(self, text, exclude_id=None):
        """重复通知检测: 返回 (最大相似度, 最相似公告 id), 公告向量矩阵一次点积完成。"""
        with self._lock:
            if not self.notice_entries:
                return 0.0, None
            q = self.embed(text)
            ids = np.array([int(e["id"]) for e in self.notice_entries], dtype=np.int64)
            scores = self._notice_vectors @ q
            if exclude_id is not None:
                scores = np.where(ids == int(exclude_id), -np.inf, scores)
            best = int(np.argmax(scores))
            if not np.isfinite(scores[best]) or scores[best] <= 0:
                return 0.0, None
            return round(float(scores[best]), 4), int(ids[best])

    def stats(self):
        with self._lock:
            return {
                "engine": "FAISS-IDMap" if (HAS_FAISS and self.index is not None) else "numpy-cosine",
                "dim": config.EMBED_DIM,
                "datasetSize": len(self.dataset_texts),
                "noticeSize": len(self.notice_entries),
            }
