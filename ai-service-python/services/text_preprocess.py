"""文本预处理: 清洗、分句、分词(字符级 + jieba 词级)。"""
import re

try:
    import jieba
    jieba.setLogLevel(20)
    HAS_JIEBA = True
except Exception:  # jieba 未安装时降级为字符切分
    HAS_JIEBA = False

_CN_PUNCT = re.compile(r"[^\u4e00-\u9fa5a-zA-Z0-9]")


def clean(text: str) -> str:
    """去除多余空白与特殊符号, 保留中英文数字。"""
    if not text:
        return ""
    text = re.sub(r"<[^>]+>", " ", text)          # 去 HTML 标签
    text = re.sub(r"http\S+", " ", text)          # 去链接
    text = re.sub(r"\s+", " ", text)
    return text.strip()


def split_sentences(text: str):
    """按中英文标点分句。"""
    parts = re.split(r"[。！？!?；;\n]", text)
    return [p.strip() for p in parts if len(p.strip()) > 3]


def char_tokens(text: str):
    """字符级 token: 适配 TextCNN 的轻量词表, 避免未登录词。"""
    return list(_CN_PUNCT.sub("", clean(text)))


def word_tokens(text: str):
    """词级 token: 用于关键词提取与摘要。"""
    text = clean(text)
    if HAS_JIEBA:
        return [w for w in jieba.lcut(text) if len(w.strip()) > 1]
    return [text[i:i + 2] for i in range(max(0, len(text) - 1))]


# 简易停用词
STOPWORDS = set("""的 了 和 与 及 在 是 为 将 对 等 我 我们 你 你们 请 通知 关于 有关 相关
以及 进行 可以 同学 同学们 各 各位 一个 这个 通过 并 于 中 上 下 后 前""".split())
