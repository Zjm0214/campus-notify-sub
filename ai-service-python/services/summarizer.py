"""抽取式摘要: 词频打分 + 位置加权, 输出 1~2 句, 不超过 120 字。"""
from collections import Counter

from .text_preprocess import split_sentences, word_tokens, STOPWORDS


def summarize(text: str, max_len: int = 120) -> str:
    text = (text or "").strip()
    if not text:
        return ""
    if len(text) <= max_len:
        return text

    sentences = split_sentences(text)
    if not sentences:
        return text[:max_len] + "..."

    words = [w for w in word_tokens(text) if w not in STOPWORDS]
    freq = Counter(words)
    if not freq:
        return text[:max_len] + "..."

    max_freq = max(freq.values())
    scores = {}
    for idx, sent in enumerate(sentences):
        sw = [w for w in word_tokens(sent) if w not in STOPWORDS]
        if not sw:
            continue
        base = sum(freq[w] / max_freq for w in sw) / len(sw)
        position_bonus = 0.3 if idx == 0 else 0.0
        scores[sent] = base + position_bonus

    ranked = sorted(scores.items(), key=lambda x: x[1], reverse=True)
    result = ""
    for sent, _ in ranked:
        if len(result) + len(sent) > max_len:
            continue
        result += sent + "。"
        if len(result) >= 50:
            break
    return result.rstrip("。") + "。" if result else text[:max_len] + "..."
