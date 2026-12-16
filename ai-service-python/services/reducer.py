"""向量降维与消融实验: PCA / LDA 二维坐标 + KNN 交叉验证。

口径说明:
- 散点图只做可视化, 允许在全量向量上拟合;
- 消融实验的 PCA/LDA 全部放进 Pipeline 内部, 每个交叉验证折只用训练折拟合降维器,
  评估折不参与降维拟合, 避免"先全样本 fit_transform 再 CV"导致的指标泄漏;
- 数据集在服务启动后不变, 结果按(方法 + 向量矩阵签名)记忆化, 不重复计算。
"""
import threading

import numpy as np
from sklearn.decomposition import PCA
from sklearn.discriminant_analysis import LinearDiscriminantAnalysis
from sklearn.model_selection import StratifiedKFold, cross_val_score
from sklearn.neighbors import KNeighborsClassifier
from sklearn.pipeline import Pipeline

_CACHE = {}
_CACHE_LOCK = threading.Lock()
_CACHE_LIMIT = 8


def _signature(vectors, labels):
    """数据集签名: 形状 + 标签 + 向量数值摘要, 数据变化时自动失效。"""
    X = np.asarray(vectors, dtype=np.float64)
    return (X.shape, len(labels), round(float(np.abs(X).sum()), 6))


def _cached(key, builder):
    with _CACHE_LOCK:
        hit = _CACHE.get(key)
    if hit is not None:
        return hit
    value = builder()
    with _CACHE_LOCK:
        if len(_CACHE) >= _CACHE_LIMIT:
            _CACHE.clear()
        _CACHE[key] = value
    return value


def _points_2d(coords, labels, texts):
    return [
        {"x": round(float(coords[i][0]), 4), "y": round(float(coords[i][1]), 4),
         "label": labels[i], "text": texts[i][:60], "index": i}
        for i in range(len(labels))
    ]


def scatter(vectors, labels, texts, method="pca"):
    """返回二维散点坐标(供 ECharts 渲染), 结果按数据集签名缓存。"""
    key = ("scatter", method, _signature(vectors, labels))
    return _cached(key, lambda: _build_scatter(vectors, labels, texts, method))


def _build_scatter(vectors, labels, texts, method):
    X = np.asarray(vectors, dtype=np.float64)
    if method == "lda":
        reducer = LinearDiscriminantAnalysis(n_components=2)
        coords = reducer.fit_transform(X, labels)
    else:
        reducer = PCA(n_components=2, random_state=42)
        coords = reducer.fit_transform(X)
    return {
        "method": "LDA" if method == "lda" else "PCA",
        "points": _points_2d(coords, labels, texts),
        "explainedVariance": round(float(np.sum(reducer.explained_variance_ratio_)), 4) if method != "lda" else None,
        "fitScope": "visualization-only (全量向量仅用于画图, 不产生评估指标)",
    }


def ablation(vectors, labels):
    """消融对比: 原始64维 / Pipeline(PCA16+KNN) / Pipeline(LDA5+KNN) 的分层 3 折 CV 准确率。"""
    key = ("ablation", _signature(vectors, labels))
    return _cached(key, lambda: _build_ablation(vectors, labels))


def _build_ablation(vectors, labels):
    X = np.asarray(vectors, dtype=np.float64)
    y = np.asarray(labels)
    items = [
        {"name": "原始向量(64维)", "value": _cv(X, y)},
        {"name": "PCA(16维)", "value": _cv(X, y, ("pca", PCA(n_components=16, random_state=42)))},
    ]
    n_lda = min(5, len(set(labels)) - 1)
    if n_lda >= 1:
        items.append({"name": f"LDA({n_lda}维)",
                      "value": _cv(X, y, ("lda", LinearDiscriminantAnalysis(n_components=n_lda)))})
    return items


def _cv(X, y, reducer=None):
    """降维器放进 Pipeline, 每个 CV 折仅用训练折拟合, 评估折保持"未见"。"""
    clf = KNeighborsClassifier(n_neighbors=5)
    model = Pipeline([(reducer[0], reducer[1]), ("knn", clf)]) if reducer else clf
    cv = StratifiedKFold(n_splits=3, shuffle=True, random_state=42)
    try:
        return round(float(cross_val_score(model, X, y, cv=cv, scoring="accuracy").mean()), 4)
    except Exception as e:
        print(f"[reducer] 交叉验证失败: {e}")
        return 0.0
