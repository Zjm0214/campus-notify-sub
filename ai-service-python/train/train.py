"""训练脚本:
1) PyTorch 训练字符级 TextCNN(小数据集下用 5 个随机种子做集成, 降低方差),
   导出单个 models/textcnn.onnx 与 models/vocab.json;
2) 训练 / 评估严格分离: 分层留出 20% 只做最终评估, 训练样本不参与指标计算;
3) 指标由 onnxruntime 在留出集上计算, 与线上推理路径完全一致;
4) 额外做 5 折交叉验证, 给出更稳的准确率均值 / 标准差, 一并写入 metrics.json;
5) 重要度: 当前交付为规则打分(可解释公式), 不再用启发式软标签蒸馏 MLP,
   避免"训练目标本身就是公式"的伪模型。

用法:
    cd ai-service-python
    pip install -r requirements-train.txt     # torch + onnx
    python train/train.py
"""
import json
import os
import random
import sys
from datetime import date

import numpy as np
import pandas as pd

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

import config  # noqa: E402
from services.metrics import evaluate, holdout_indices, save_metrics  # noqa: E402
from services.text_preprocess import char_tokens  # noqa: E402

import torch  # noqa: E402
import torch.nn as nn  # noqa: E402
from sklearn.model_selection import StratifiedKFold  # noqa: E402

PAD, UNK = 0, 1
ENSEMBLE_SEEDS = (0, 1, 2, 3, 4)
EPOCHS = 40
BATCH_SIZE = 16
LR = 1e-3
WEIGHT_DECAY = 1e-2
DROPOUT = 0.5
AUG_COPIES = 8
AUG_DROP = 0.12
SEED = 42
MAX_LEN = config.MAX_LEN


# ---------------------------------------------------------------- 数据
def load_data():
    df = pd.read_csv(config.DATASET_PATH).dropna(subset=["text", "label"])
    return df[df["label"].isin(config.CATEGORIES)].reset_index(drop=True)


def build_vocab(texts):
    chars = sorted({c for t in texts for c in char_tokens(t)})
    vocab = {"<PAD>": PAD, "<UNK>": UNK}
    for c in chars:
        vocab[c] = len(vocab)
    return vocab


def encode(text, vocab):
    """与线上 TextClassifier._encode 完全一致: 先 char_tokens 清洗, 再补齐 / 截断到 MAX_LEN。"""
    ids = [vocab.get(c, UNK) for c in char_tokens(text)[:MAX_LEN]]
    ids += [PAD] * (MAX_LEN - len(ids))
    return ids


def _drop_chars(text, rng, p=AUG_DROP):
    """字符随机丢弃增强: 90 条样本无法直接训出 CNN, 仅在训练折内做增强。"""
    out = "".join(c for c in char_tokens(text) if rng.random() > p)
    return out if len(out) > 8 else text


# ---------------------------------------------------------------- 模型
class TextCNN(nn.Module):
    def __init__(self, vocab_size, num_classes, emb_dim=16, num_filters=16, dropout=DROPOUT):
        super().__init__()
        self.embedding = nn.Embedding(vocab_size, emb_dim, padding_idx=PAD)
        self.convs = nn.ModuleList([nn.Conv1d(emb_dim, num_filters, k) for k in (2, 3, 4)])
        self.dropout = nn.Dropout(dropout)
        self.fc = nn.Linear(num_filters * 3, num_classes)

    def forward(self, x):
        emb = self.embedding(x).permute(0, 2, 1)          # (N, emb, L)
        feats = [torch.relu(conv(emb)).max(dim=2).values for conv in self.convs]
        return self.fc(self.dropout(torch.cat(feats, dim=1)))


class TextCNNEnsemble(nn.Module):
    """多随机种子集成: 输出各子模型 logits 的均值, 导出后仍是单个 ONNX。"""

    def __init__(self, models):
        super().__init__()
        self.models = nn.ModuleList(models)

    def forward(self, x):
        return torch.stack([m(x) for m in self.models], dim=0).mean(dim=0)


def build_dataset(indices, texts, label_ids, vocab):
    """训练集 + 字符丢弃增强(增强只作用于传入的训练索引)。"""
    rng = random.Random(SEED)
    rows, targets = [], []
    for i in indices:
        rows.append(encode(texts[i], vocab))
        targets.append(label_ids[i])
        for _ in range(AUG_COPIES):
            rows.append(encode(_drop_chars(texts[i], rng), vocab))
            targets.append(label_ids[i])
    return np.array(rows, dtype=np.int64), np.array(targets, dtype=np.int64)


def train_one(X, y, vocab_size, num_classes, seed):
    torch.manual_seed(seed)
    model = TextCNN(vocab_size, num_classes)
    loader = torch.utils.data.DataLoader(
        torch.utils.data.TensorDataset(torch.from_numpy(X), torch.from_numpy(y)),
        batch_size=BATCH_SIZE, shuffle=True,
        generator=torch.Generator().manual_seed(seed),
    )
    criterion = nn.CrossEntropyLoss()
    optimizer = torch.optim.Adam(model.parameters(), lr=LR, weight_decay=WEIGHT_DECAY)
    model.train()
    for _ in range(EPOCHS):
        for bx, by in loader:
            optimizer.zero_grad()
            criterion(model(bx), by).backward()
            optimizer.step()
    model.eval()
    return model


def train_ensemble(indices, texts, label_ids, vocab, num_classes):
    X, y = build_dataset(indices, texts, label_ids, vocab)
    models = [train_one(X, y, len(vocab), num_classes, seed) for seed in ENSEMBLE_SEEDS]
    ensemble = TextCNNEnsemble(models)
    ensemble.eval()
    return ensemble


def export_onnx(model, path):
    dummy = torch.zeros((1, MAX_LEN), dtype=torch.long)
    torch.onnx.export(
        model, dummy, path,
        input_names=["input_ids"], output_names=["logits"],
        dynamic_axes={"input_ids": {0: "batch", 1: "length"}, "logits": {0: "batch"}},
        opset_version=12, dynamo=False,
    )


def onnx_predictor(model_path, vocab, labels):
    """用 onnxruntime 复现线上推理, 保证评估口径与运行态一致。"""
    import onnxruntime as ort

    session = ort.InferenceSession(model_path, providers=["CPUExecutionProvider"])
    input_name = session.get_inputs()[0].name

    def predict(text):
        logits = session.run(None, {input_name: np.array([encode(text, vocab)], dtype=np.int64)})[0][0]
        e = np.exp(logits - np.max(logits))
        probs = e / e.sum()
        idx = int(np.argmax(probs))
        mapping = {labels[i]: round(float(probs[i]), 4) for i in range(len(labels))}
        return labels[idx], float(probs[idx]), mapping, "TextCNN-ONNX"

    return predict


# ---------------------------------------------------------------- 交叉验证
def cross_validate(texts, label_ids, vocab, num_classes, folds=5):
    skf = StratifiedKFold(n_splits=folds, shuffle=True, random_state=SEED)
    scores = []
    y_arr = np.asarray(label_ids)
    for i, (tr, va) in enumerate(skf.split(np.zeros(len(texts)), y_arr), start=1):
        ensemble = train_ensemble(tr.tolist(), texts, label_ids, vocab, num_classes)
        with torch.no_grad():
            pred = ensemble(torch.from_numpy(np.array([encode(texts[j], vocab) for j in va], dtype=np.int64)))
        acc = float((pred.argmax(dim=1).numpy() == y_arr[va]).mean())
        scores.append(acc)
        print(f"  fold {i}/{folds} accuracy={acc:.4f}")
    return {
        "folds": folds,
        "accuracyMean": round(float(np.mean(scores)), 4),
        "accuracyStd": round(float(np.std(scores)), 4),
        "scores": [round(s, 4) for s in scores],
        "protocol": "StratifiedKFold(shuffle, seed=42), 每折独立重训集成模型, 验证折不参与拟合",
    }


def main():
    df = load_data()
    labels = config.CATEGORIES
    label2id = {l: i for i, l in enumerate(labels)}
    texts = df["text"].tolist()
    y_str = df["label"].tolist()
    y_all = np.array([label2id[l] for l in y_str], dtype=np.int64)

    # 训练 / 评估分离: 留出集只用于最终评估
    train_idx, eval_idx = holdout_indices(y_str)
    # 词表也只从训练集字符构建, 避免评估集字符进入词表
    vocab = build_vocab([texts[i] for i in train_idx])

    print(f"[data] 样本数={len(texts)}, 类别数={len(labels)}, 词表大小={len(vocab)}, MAX_LEN={MAX_LEN}")
    print(f"[split] 训练={len(train_idx)} 评估={len(eval_idx)} (stratified holdout, seed={SEED})")

    print(f"[train] TextCNN 集成训练中 ({len(ENSEMBLE_SEEDS)} 个种子, 字符丢弃增强 ×{AUG_COPIES}) ...")
    ensemble = train_ensemble(train_idx.tolist(), texts, y_all, vocab, len(labels))
    export_onnx(ensemble, config.CNN_MODEL_PATH)
    with open(config.VOCAB_PATH, "w", encoding="utf-8") as f:
        json.dump({"vocab": vocab, "labels": labels, "maxLen": MAX_LEN,
                   "tokenizer": "char", "ensembleSize": len(ENSEMBLE_SEEDS)},
                  f, ensure_ascii=False)
    print(f"[export] {config.CNN_MODEL_PATH}\n[export] {config.VOCAB_PATH}")

    print("[eval] 用 onnxruntime 在留出集上评估 ...")
    predictor = onnx_predictor(config.CNN_MODEL_PATH, vocab, labels)
    metrics = evaluate(texts, y_str, predictor, indices=eval_idx, engine="TextCNN-ONNX")
    metrics["metricsSource"] = "trained-holdout"
    metrics["inference"] = "onnxruntime"
    metrics["trainedAt"] = date.today().isoformat()
    metrics["model"] = {
        "family": "char-level TextCNN",
        "ensembleSize": len(ENSEMBLE_SEEDS),
        "maxLen": MAX_LEN,
        "trainSamples": int(len(train_idx)),
        "augmentedSamples": int(len(train_idx) * (AUG_COPIES + 1)),
    }
    metrics["note"] = ("留出集 18 条样本量很小, 单次精度波动大, 稳健口径请优先参考 crossValidation; "
                       "重要度为规则打分(heuristic-rule), 未训练 MLP。")

    print(f"[eval] holdout accuracy={metrics['accuracy']} precision={metrics['precision']} "
          f"recall={metrics['recall']} f1={metrics['f1']}")

    print("[cv] 5 折交叉验证 ...")
    metrics["crossValidation"] = cross_validate(texts, y_all, vocab, len(labels))
    print(f"[cv] accuracy={metrics['crossValidation']['accuracyMean']} "
          f"± {metrics['crossValidation']['accuracyStd']}")

    save_metrics(metrics)
    print(f"[done] 指标已写入 {config.METRICS_PATH}")
    print("[done] 重要度使用规则打分(heuristic-rule), 无 MLP 蒸馏模型; 重启 AI 服务即可加载 ONNX 分类模型。")


if __name__ == "__main__":
    main()
