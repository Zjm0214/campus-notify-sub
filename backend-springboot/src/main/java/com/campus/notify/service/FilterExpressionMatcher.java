package com.campus.notify.service;

import com.campus.notify.entity.Notice;
import com.campus.notify.entity.Subscription;
import com.campus.notify.entity.User;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.List;

/**
 * 自定义筛选表达式求值。
 * 支持语法(多个条件用 and / 且 连接):
 *   tag=讲座
 *   tag包含讲座
 *   category=讲座活动
 *   grade=2023
 *   major包含计算机
 *   urgent=true
 * 例: tag=讲座 and grade=2023
 */
@Component
public class FilterExpressionMatcher {

    public boolean matches(String expr, Notice notice, Subscription sub, User user) {
        if (expr == null || expr.isBlank()) {
            return false;
        }
        String[] conditions = expr.toLowerCase().split("\\s+(and|&&|且)\\s+|;|；");
        for (String raw : conditions) {
            if (raw.isBlank()) {
                continue;
            }
            if (!evalOne(raw.trim(), notice, user)) {
                return false;
            }
        }
        return true;
    }

    private boolean evalOne(String cond, Notice notice, User user) {
        String op = cond.contains("包含") || cond.contains("contains") ? "contains" : "=";
        String[] kv = op.equals("contains")
                ? cond.split("包含|contains", 2)
                : cond.split("=", 2);
        if (kv.length != 2) {
            return false;
        }
        String field = kv[0].trim();
        String value = kv[1].trim();
        String actual = switch (field) {
            case "tag", "标签" -> notice.getTags();
            case "category", "类别" -> notice.getCategory();
            case "grade", "年级" -> user.getGrade();
            case "major", "专业" -> user.getMajor();
            case "title", "标题" -> notice.getTitle();
            case "urgent" -> String.valueOf(Boolean.TRUE.equals(notice.getUrgent()));
            default -> null;
        };
        if (actual == null) {
            return false;
        }
        if (op.equals("contains")) {
            return actual.contains(value);
        }
        // 标签是逗号分隔的多值字段, 等值比较需要命中其中任意一个标签
        if ("tag".equals(field) || "标签".equals(field)) {
            return splitCsv(actual).stream().anyMatch(tag -> tag.equalsIgnoreCase(value));
        }
        return actual.equalsIgnoreCase(value);
    }

    /** 解析逗号分隔字符串 */
    public static List<String> splitCsv(String csv) {
        if (csv == null || csv.isBlank()) {
            return List.of();
        }
        return Arrays.stream(csv.split("[,，]"))
                .map(String::trim).filter(s -> !s.isEmpty()).toList();
    }
}
