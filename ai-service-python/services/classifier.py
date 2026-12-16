"""文本分类: 优先加载 TextCNN ONNX 推理, 模型缺失时降级为关键词规则分类。"""
import json
import os

import numpy as np

import config

try:
    import onnxruntime as ort
    HAS_ORT = True
except Exception:
    HAS_ORT = False

# 规则兜底: 关键词 -> 类别
RULE_KEYWORDS = {
    "教务通知": ["选课", "考试", "成绩", "学籍", "毕业设计", "教材", "补考", "转专业", "培养方案", "四六级", "教室", "学分"],
    "讲座活动": ["讲座", "报告", "沙龙", "分享会", "读书会", "大赛", "文化节", "晚会", "辩论", "论坛", "社团", "摄影展"],
    "奖助学金": ["奖学金", "助学金", "助学贷款", "勤工助学", "困难补助", "评优", "三好学生", "学费减免", "综测", "资助"],
    "就业实习": ["招聘", "实习", "就业", "简历", "面试", "三方协议", "校招", "双选会", "选调生", "创业", "名企"],
    "校园安全": ["消防", "诈骗", "宿舍检查", "实验室安全", "交通", "防汛", "溺水", "心理普查", "门禁", "用电", "应急"],
    "生活服务": ["图书馆", "食堂", "报修", "校医院", "快递", "校园网", "水电", "校车", "浴室", "超市", "洗衣", "行李托运"],
}


class TextClassifier:
    def __init__(self):
        self.session = None
        self.vocab = {}
        self.labels = config.CATEGORIES
        self._load()

    def _load(self):
        if not (HAS_ORT and os.path.exists(config.CNN_MODEL_PATH) and os.path.exists(config.VOCAB_PATH)):
            return
        try:
            with open(config.VOCAB_PATH, "r", encoding="utf-8") as f:
                data = json.load(f)
            self.vocab = data.get("vocab", {})
            self.labels = data.get("labels", config.CATEGORIES)
            self.session = ort.InferenceSession(config.CNN_MODEL_PATH, providers=["CPUExecutionProvider"])
        except Exception as e:  # 模型损坏时仍可降级运行
            print(f"[classifier] ONNX 加载失败, 使用规则兜底: {e}")
            self.session = None

    @property
    def engine(self):
        return "TextCNN-ONNX" if self.session else "rule-fallback"

    def info(self):
        """对外暴露的分类引擎信息, 避免文档与实际加载状态不一致。"""
        return {
            "engine": self.engine,
            "onnxLoaded": self.session is not None,
            "modelPath": os.path.basename(config.CNN_MODEL_PATH),
            "modelExists": os.path.exists(config.CNN_MODEL_PATH),
            "vocabSize": len(self.vocab),
            "labels": self.labels,
        }

    def _encode(self, text):
        from .text_preprocess import char_tokens
        chars = char_tokens(text)[: config.MAX_LEN]
        ids = [self.vocab.get(c, 1) for c in chars]  # 1 = UNK
        ids += [0] * (config.MAX_LEN - len(ids))
        return np.array([ids], dtype=np.int64)

    def predict(self, text: str):
        """返回 (类别, 置信度, 各类概率字典, 引擎标记)"""
        if self.session:
            try:
                inputs = {self.session.get_inputs()[0].name: self._encode(text)}
                logits = self.session.run(None, inputs)[0][0]
                probs = _softmax(np.array(logits, dtype=np.float64))
                idx = int(np.argmax(probs))
                mapping = {self.labels[i]: round(float(probs[i]), 4) for i in range(len(self.labels))}
                return self.labels[idx], float(probs[idx]), mapping, self.engine
            except Exception as e:
                print(f"[classifier] 推理异常, 降级规则: {e}")
        return self._rule_predict(text)

    def _rule_predict(self, text: str):
        scores = {}
        for cat, words in RULE_KEYWORDS.items():
            score = sum(2 if w in text else 0 for w in words)
            scores[cat] = score
        total = sum(scores.values())
        if total == 0:
            # 无命中: 使用最短距离的均匀分布, 置信度较低
            probs = {c: round(1.0 / len(self.labels), 4) for c in self.labels}
            return "生活服务", 0.34, probs, self.engine
        probs = {c: round(v / total, 4) for c, v in scores.items()}
        best = max(scores, key=scores.get)
        return best, float(probs[best]), probs, self.engine


def _softmax(x):
    e = np.exp(x - np.max(x))
    return e / e.sum()
