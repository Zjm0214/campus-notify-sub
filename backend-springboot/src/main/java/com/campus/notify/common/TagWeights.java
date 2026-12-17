package com.campus.notify.common;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 兴趣标签权重的解析/序列化工具。
 * 权重取值 0-5: 数值越高该类信息越优先; 0 表示不接收该类推送; 未设置的标签按 1 计。
 */
public final class TagWeights {

    public static final int MIN = 0;
    public static final int MAX = 5;
    public static final int DEFAULT = 1;

    private TagWeights() {
    }

    /** 解析 "讲座:5,竞赛:2"; 非法片段忽略, 越界值截断到 [0,5] */
    public static Map<String, Integer> parse(String csv) {
        Map<String, Integer> result = new LinkedHashMap<>();
        if (csv == null || csv.isBlank()) {
            return result;
        }
        for (String part : csv.split("[,，]")) {
            String[] kv = part.split("[:：]", 2);
            if (kv.length != 2 || kv[0].isBlank()) {
                continue;
            }
            try {
                result.put(kv[0].trim(), clamp(Integer.parseInt(kv[1].trim())));
            } catch (NumberFormatException ignored) {
                // 非法数字直接丢弃
            }
        }
        return result;
    }

    /** 序列化为 "讲座:5,竞赛:2" */
    public static String format(Map<String, Integer> weights) {
        if (weights == null || weights.isEmpty()) {
            return "";
        }
        return weights.entrySet().stream()
                .map(e -> e.getKey() + ":" + clamp(e.getValue()))
                .collect(Collectors.joining(","));
    }

    /** 只保留用户已选标签的权重, 并按标签顺序输出 */
    public static Map<String, Integer> normalize(List<String> tags, Map<String, Integer> weights) {
        Map<String, Integer> result = new LinkedHashMap<>();
        if (tags == null || weights == null) {
            return result;
        }
        for (String tag : tags) {
            Integer raw = weights.get(tag);
            if (raw != null) {
                result.put(tag, clamp(raw));
            }
        }
        return result;
    }

    /** 取某标签权重, 未设置时返回默认 1 */
    public static int weightOf(Map<String, Integer> weights, String tag) {
        if (weights == null || tag == null) {
            return DEFAULT;
        }
        return weights.getOrDefault(tag, DEFAULT);
    }

    public static int clamp(Integer value) {
        if (value == null) {
            return DEFAULT;
        }
        return Math.max(MIN, Math.min(MAX, value));
    }
}
