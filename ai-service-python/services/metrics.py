"""模型评估: 严格训练/评估分离, 精度指标只统计训练时未见过的留出样本。

说明:
- 训练脚本(train/train.py)与在线服务(app.py)使用同一套分层留出切分,
  保证"评估集"永远不参与拟合;
- 若 metrics.json 缺失, 服务端只会在留出集上补算, 不会再拿全量数据(含训练样本)评估。
"""
import json
import os

import numpy as np
from sklearn.metrics import (accuracy_score, confusion_matrix, f1_score,
                             precision_recall_curve, precision_score, recall_score)
from sklearn.model_selection import train_test_split

import config

HOLDOUT_RATIO = 0.2
SPLIT_SEED = 42


def holdout_indices(labels, test_size=HOLDOUT_RATIO, seed=SPLIT_SEED):
    """分层留出切分: 返回 (训练索引, 评估索引), 训练与评估样本互斥。"""
    labels = np.asarray(labels)
    idx = np.arange(len(labels))
    # 某些类别样本过少时 stratify 会报错, 此时退化为普通随机切分
    try:
        train_idx, eval_idx = train_test_split(
            idx, test_size=test_size, random_state=seed, stratify=labels)
    except ValueError:
        train_idx, eval_idx = train_test_split(
            idx, test_size=test_size, random_state=seed)
    return np.sort(train_idx), np.sort(eval_idx)


def split_meta(labels, test_size=HOLDOUT_RATIO, seed=SPLIT_SEED):
    """切分元信息, 随指标一起落盘, 便于核对指标口径。"""
    train_idx, eval_idx = holdout_indices(labels, test_size, seed)
    return {
        "strategy": "stratified-holdout",
        "seed": seed,
        "trainSize": int(len(train_idx)),
        "evalSize": int(len(eval_idx)),
        "evalRatio": round(float(len(eval_idx)) / max(len(labels), 1), 4),
        "trainEvalOverlap": 0,
    }


def evaluate(dataset_texts, dataset_labels, predictor, indices=None, engine=None):
    """在指定样本(默认留出集)上评估。predictor(text) -> (label, conf, probs, engine)。

    indices 必须来自 holdout_indices 的第二个返回值, 避免把训练样本算进指标。
    """
    labels = config.CATEGORIES
    if indices is None:
        _, indices = holdout_indices(dataset_labels)
    texts = [dataset_texts[i] for i in indices]
    truths = [dataset_labels[i] for i in indices]

    y_true, y_pred, proba_rows = [], [], []
    for text, label in zip(texts, truths):
        pred, _conf, probs, _engine = predictor(text)
        y_true.append(label)
        y_pred.append(pred)
        proba_rows.append([probs.get(c, 0.0) for c in labels])

    cm = confusion_matrix(y_true, y_pred, labels=labels).tolist()
    proba = np.array(proba_rows)
    y_bin = np.array([[1 if l == c else 0 for c in labels] for l in y_true])

    per_class = {}
    for i, c in enumerate(labels):
        pred_bin = (proba[:, i] >= 0.5).astype(int)
        per_class[c] = {
            "precision": round(float(precision_score(y_bin[:, i], pred_bin, zero_division=0)), 4),
            "recall": round(float(recall_score(y_bin[:, i], pred_bin, zero_division=0)), 4),
        }

    if engine is None:
        owner = getattr(predictor, "__self__", None)
        engine = getattr(owner, "engine", "unknown")

    return {
        "engine": engine,
        "accuracy": round(float(accuracy_score(y_true, y_pred)), 4),
        "precision": round(float(precision_score(y_true, y_pred, average="macro", zero_division=0)), 4),
        "recall": round(float(recall_score(y_true, y_pred, average="macro", zero_division=0)), 4),
        "f1": round(float(f1_score(y_true, y_pred, average="macro", zero_division=0)), 4),
        "labels": labels,
        "confusionMatrix": cm,
        "perClass": per_class,
        "prCurve": _macro_pr_curve(y_bin, proba),
        "sampleCount": len(y_true),
        "datasetSize": len(dataset_texts),
        "split": split_meta(dataset_labels),
        "evalProtocol": "holdout-only (训练样本不参与评估)",
    }


def _macro_pr_curve(y_bin, proba, points=30):
    """宏平均 PR 曲线: 按召回率网格插值后平均。"""
    recalls = np.linspace(0, 1, points)
    precisions = np.zeros_like(recalls)
    for i in range(y_bin.shape[1]):
        p, r, _ = precision_recall_curve(y_bin[:, i], proba[:, i])
        # precision_recall_curve 的 recall 递减, 插值需升序
        order = np.argsort(r)
        precisions += np.interp(recalls, r[order], p[order])
    precisions /= y_bin.shape[1]
    return [{"precision": round(float(p), 4), "recall": round(float(r), 4)}
            for r, p in zip(recalls, precisions)]


def load_metrics():
    if os.path.exists(config.METRICS_PATH):
        with open(config.METRICS_PATH, "r", encoding="utf-8") as f:
            return json.load(f)
    return None


def save_metrics(metrics):
    with open(config.METRICS_PATH, "w", encoding="utf-8") as f:
        json.dump(metrics, f, ensure_ascii=False, indent=2)
