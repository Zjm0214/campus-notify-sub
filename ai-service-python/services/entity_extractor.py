"""实体抽取: 截止时间 + 面向人群(规则 + 正则, 无需额外模型, 稳定可解释)。"""
import re
from datetime import datetime, timedelta

DATE_PATTERNS = [
    (r"(20\d{2})[年\-/.](\d{1,2})[月\-/.](\d{1,2})日?\s*(\d{1,2})[:：](\d{2})?", "ymd_hm"),
    (r"(20\d{2})[年\-/.](\d{1,2})[月\-/.](\d{1,2})日?", "ymd"),
    (r"(\d{1,2})月(\d{1,2})日\s*(\d{1,2})[:：](\d{2})?", "md_hm"),
    (r"(\d{1,2})月(\d{1,2})日", "md"),
]

AUDIENCE_RULES = [
    (r"全体(在?校)?(本科生|学生|研究生|师生)", "全体学生"),
    (r"(20\d{2})级", None),          # 动态处理
    (r"大[一二三四]", None),
    (r"研[一二三]", None),
    (r"研究生|硕士|博士", "研究生"),
    (r"本科生|本科", "本科生"),
    (r"(\S{2,10}学院)", None),
    (r"计算机|软件工程|人工智能|大数据", "计算机相关专业"),
    (r"新生", "新生"),
]

DEADLINE_KEYWORDS = ["截止", "报名", "提交", "申请", "截至", "deadline", "前完成", "之前"]


def _safe_dt(y, m, d, hh=23, mm=59):
    try:
        return datetime(int(y), int(m), int(d), int(hh or 23), int(mm or 59))
    except Exception:
        return None


def extract_deadline(text: str):
    """返回 (截止时间字符串 or None, 是否含截止语义)。命中关键词上下文优先。"""
    text = text or ""
    has_keyword = any(k in text for k in DEADLINE_KEYWORDS)
    candidates = []
    for pattern, kind in DATE_PATTERNS:
        for m in re.finditer(pattern, text):
            g = m.groups()
            if kind == "ymd_hm":
                dt = _safe_dt(g[0], g[1], g[2], g[3], g[4])
            elif kind == "ymd":
                dt = _safe_dt(g[0], g[1], g[2])
            elif kind == "md_hm":
                dt = _safe_dt(datetime.now().year, g[0], g[1], g[2], g[3])
            else:
                dt = _safe_dt(datetime.now().year, g[0], g[1])
            if dt:
                candidates.append((m.start(), dt))
    if not candidates:
        return None, has_keyword
    # 若日期附近出现截止类关键词, 提升优先级
    def score(item):
        pos, _ = item
        window = text[max(0, pos - 15): pos + 15]
        return 0 if any(k in window for k in DEADLINE_KEYWORDS) else 1
    candidates.sort(key=lambda x: (score(x), x[0]))
    return candidates[0][1].strftime("%Y-%m-%d %H:%M"), has_keyword


def extract_audience(text: str) -> str:
    """抽取面向人群, 多个命中时用 / 连接, 去重。"""
    text = text or ""
    found = []
    for pattern, label in AUDIENCE_RULES:
        m = re.search(pattern, text)
        if not m:
            continue
        if label is None:
            val = m.group(0)
            # 学院类截取合理长度
            if val.endswith("学院") and len(val) > 8:
                val = val[-8:]
        else:
            val = label
        if val not in found:
            found.append(val)
    return " / ".join(found[:3]) if found else "未明确"
