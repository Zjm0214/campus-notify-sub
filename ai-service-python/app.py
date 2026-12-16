"""校园信息智能订阅系统 - AI 推理服务 (FastAPI)

启动: uvicorn app:app --host 0.0.0.0 --port 8000
接口: /predict /duplicate /embed /index /search /metrics /scatter /ablation /health
"""
import os
import sys

import pandas as pd
from fastapi import FastAPI, Query
from fastapi.middleware.cors import CORSMiddleware
from pydantic import BaseModel, Field

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

import config
from services.classifier import TextClassifier
from services.entity_extractor import extract_audience, extract_deadline
from services.importance import ImportanceScorer
from services.metrics import evaluate, holdout_indices, load_metrics, save_metrics
from services.reducer import ablation, scatter
from services.summarizer import summarize
from services.vector_store import VectorStore

app = FastAPI(title="Campus Notify AI Service", version="1.0.0")
app.add_middleware(
    CORSMiddleware, allow_origins=["*"], allow_methods=["*"], allow_headers=["*"],
)

# ---------------- 全局组件 ----------------
df = pd.read_csv(config.DATASET_PATH).dropna(subset=["text", "label"])
DATASET_TEXTS = df["text"].tolist()
DATASET_LABELS = df["label"].tolist()

classifier = TextClassifier()
importance = ImportanceScorer()
store = VectorStore(DATASET_TEXTS, DATASET_LABELS)

metrics_cache = load_metrics()
if metrics_cache is None:
    # 指标缺失时只在留出集上补算, 绝不把训练样本算进精度
    _, eval_idx = holdout_indices(DATASET_LABELS)
    metrics_cache = evaluate(DATASET_TEXTS, DATASET_LABELS, classifier.predict,
                             indices=eval_idx, engine=classifier.engine)
    metrics_cache["metricsSource"] = "bootstrap-holdout"
    save_metrics(metrics_cache)
elif metrics_cache.get("engine") != classifier.engine:
    # 交付指标来自训练时的 ONNX 引擎, 与当前运行引擎不一致时按同一留出集重算(不覆盖交付文件)
    _, eval_idx = holdout_indices(DATASET_LABELS)
    metrics_cache = evaluate(DATASET_TEXTS, DATASET_LABELS, classifier.predict,
                             indices=eval_idx, engine=classifier.engine)
    metrics_cache["metricsSource"] = "runtime-recomputed"


class PredictReq(BaseModel):
    title: str = ""
    content: str = ""


class TextReq(BaseModel):
    text: str


class IndexReq(BaseModel):
    noticeId: int
    text: str
    label: str = ""


class SearchReq(BaseModel):
    query: str
    topK: int = 5


class DuplicateReq(BaseModel):
    text: str
    noticeId: int | None = None
    threshold: float = 0.82


@app.get("/health")
def health():
    return {
        "status": "UP",
        "classifier": classifier.engine,
        "classifierInfo": classifier.info(),
        "importance": importance.engine,
        "importanceNature": importance.nature,
        "vector": store.stats(),
        "dataset": len(DATASET_TEXTS),
    }


@app.post("/predict")
def predict(req: PredictReq):
    full_text = f"{req.title} {req.content}".strip()
    category, confidence, probs, engine = classifier.predict(full_text)
    deadline, has_deadline_kw = extract_deadline(full_text)
    audience = extract_audience(full_text)
    imp_score, imp_engine = importance.score(full_text, deadline is not None, category)
    dup_score, similar_id = store.max_similarity(full_text)
    return {
        "category": category,
        "confidence": round(confidence, 4),
        "probabilities": probs,
        "engine": engine,
        "importance": imp_score,
        "importanceEngine": imp_engine,
        "importanceNature": importance.nature,
        "deadline": deadline,
        "hasDeadlineKeyword": has_deadline_kw,
        "audience": audience,
        "summary": summarize(req.content or req.title),
        "duplicate": {
            "isDuplicate": dup_score >= 0.82,
            "score": dup_score,
            "similarId": similar_id,
        },
        "vectorDim": config.EMBED_DIM,
    }


@app.post("/duplicate")
def duplicate(req: DuplicateReq):
    score, similar_id = store.max_similarity(req.text, req.noticeId)
    return {
        "isDuplicate": score >= req.threshold,
        "score": score,
        "similarId": similar_id,
        "threshold": req.threshold,
    }


@app.post("/embed")
def embed(req: TextReq):
    return {"vector": [round(float(v), 6) for v in store.embed(req.text)], "dim": config.EMBED_DIM}


@app.post("/index")
def index_notice(req: IndexReq):
    store.add_notice(req.noticeId, req.text, req.label)
    return {"success": True, "noticeId": req.noticeId, "size": store.stats()["noticeSize"]}


@app.post("/search")
def search(req: SearchReq):
    return {"query": req.query, "results": store.search(req.query, req.topK, only_notice=True)}


@app.get("/metrics")
def metrics():
    return metrics_cache


@app.get("/scatter")
def scatter_api(method: str = Query("pca", pattern="^(pca|lda)$")):
    return scatter(store.dataset_vectors, DATASET_LABELS, DATASET_TEXTS, method)


@app.get("/ablation")
def ablation_api():
    return {"items": ablation(store.dataset_vectors, DATASET_LABELS)}


@app.get("/stats")
def stats():
    return {
        "vector": store.stats(),
        "classifier": classifier.engine,
        "classifierInfo": classifier.info(),
        "importance": importance.engine,
        "importanceNature": importance.nature,
        "metricsSource": metrics_cache.get("metricsSource", "trained-holdout"),
    }


if __name__ == "__main__":
    import uvicorn

    uvicorn.run("app:app", host=config.HOST, port=config.PORT, reload=False)
