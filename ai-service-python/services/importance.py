"""公告重要度打分。

口径(务必与接口/文档保持一致):
- 默认且当前交付的路径是"规则打分": 6 维可解释特征的加权线性组合, 不依赖任何训练数据;
- 若仓库外部另有人工标注数据训练出 importance.onnx, 放入 models/ 即可自动切换为 ONNX 推理;
- 服务会在返回字段中显式给出 importanceEngine 与 importanceNature, 不会把规则打分描述成 MLP 模型。
"""
import os

import numpy as np

import config

try:
    import onnxruntime as ort
    HAS_ORT = True
except Exception:
    HAS_ORT = False

URGENT_WORDS = ["紧急", "立即", "务必", "严禁", "截止", "最后", "重要", "注意", "必须", "尽快"]

RULE_ENGINE = "heuristic-rule"
ONNX_ENGINE = "MLP-ONNX"
RULE_NATURE = "规则打分: 6 维可解释特征加权, 未使用人工标注数据训练"
ONNX_NATURE = "ONNX 回归模型: 仅在有人工标注数据并另行训练后启用"


class ImportanceScorer:
    def __init__(self):
        self.session = None
        if HAS_ORT and os.path.exists(config.IMPORTANCE_MODEL_PATH):
            try:
                self.session = ort.InferenceSession(config.IMPORTANCE_MODEL_PATH,
                                                    providers=["CPUExecutionProvider"])
            except Exception as e:
                print(f"[importance] ONNX 加载失败, 使用规则打分: {e}")

    @property
    def engine(self):
        return ONNX_ENGINE if self.session else RULE_ENGINE

    @property
    def nature(self):
        return ONNX_NATURE if self.session else RULE_NATURE

    def features(self, text: str, has_deadline: bool, category: str = ""):
        """6 维手工特征, 供规则打分与(可选)ONNX 模型共用, 保证分布一致。"""
        length = len(text)
        urgent_hits = sum(1 for w in URGENT_WORDS if w in text)
        exclam = text.count("!") + text.count("！")
        digit = sum(c.isdigit() for c in text)
        audience = 1.0 if any(k in text for k in ("全体", "同学", "学生", "年级", "学院")) else 0.0
        return np.array([[
            min(length / 500.0, 1.0),
            1.0 if has_deadline else 0.0,
            min(urgent_hits / 3.0, 1.0),
            min(exclam / 3.0, 1.0),
            min(digit / 20.0, 1.0),
            audience,
        ]], dtype=np.float32)

    def score(self, text: str, has_deadline: bool, category: str = ""):
        if self.session:
            feats = self.features(text, has_deadline, category)
            try:
                out = self.session.run(None, {self.session.get_inputs()[0].name: feats})[0]
                val = float(np.array(out).reshape(-1)[0])
                return round(min(max(val, 0.0), 1.0), 4), self.engine
            except Exception as e:
                print(f"[importance] 推理异常, 降级规则打分: {e}")
        # 规则打分: 截止时间权重最高
        length = len(text)
        urgent_hits = sum(1 for w in URGENT_WORDS if w in text)
        val = 0.25 + (0.35 if has_deadline else 0) + min(urgent_hits * 0.1, 0.3) + min(length / 2000.0, 0.1)
        return round(min(val, 1.0), 4), self.engine
