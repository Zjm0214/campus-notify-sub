"""AI 服务全局配置: 所有路径、端口集中在此, 方便本地修改。"""
import os

BASE_DIR = os.path.dirname(os.path.abspath(__file__))
MODEL_DIR = os.path.join(BASE_DIR, "models")
DATA_DIR = os.path.join(BASE_DIR, "data")
TRAIN_DIR = os.path.join(BASE_DIR, "train")
DATASET_PATH = os.path.join(TRAIN_DIR, "dataset.csv")

CNN_MODEL_PATH = os.path.join(MODEL_DIR, "textcnn.onnx")
VOCAB_PATH = os.path.join(MODEL_DIR, "vocab.json")
IMPORTANCE_MODEL_PATH = os.path.join(MODEL_DIR, "importance.onnx")
METRICS_PATH = os.path.join(MODEL_DIR, "metrics.json")

# HTTP 服务端口(与后端 application.yml 中 app.ai.base-url 保持一致)
HOST = os.getenv("AI_HOST", "0.0.0.0")
PORT = int(os.getenv("AI_PORT", "8000"))

# 文本向量维度
EMBED_DIM = 64
# TextCNN 输入序列长度(按数据集实际长度选定, 训练与推理共用)
MAX_LEN = 96

CATEGORIES = ["教务通知", "讲座活动", "奖助学金", "就业实习", "校园安全", "生活服务"]

for _d in (MODEL_DIR, DATA_DIR):
    os.makedirs(_d, exist_ok=True)
