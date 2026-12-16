package com.campus.notify.service;

import com.campus.notify.entity.Notice;
import com.campus.notify.entity.User;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 自定义筛选表达式解析与求值 */
class FilterExpressionMatcherTest {

    private final FilterExpressionMatcher matcher = new FilterExpressionMatcher();

    private final Notice notice = Notice.builder()
            .title("关于2026年春季学期选课工作的通知")
            .content("教务系统选课")
            .category("教务通知")
            .tags("讲座,选课")
            .urgent(false)
            .build();

    private final User user = User.builder().grade("2023").major("计算机科学与技术").build();

    @Test
    void blankExpressionNeverMatches() {
        assertFalse(matcher.matches(null, notice, null, user));
        assertFalse(matcher.matches("   ", notice, null, user));
    }

    @Test
    void equalsOperator() {
        assertTrue(matcher.matches("tag=讲座", notice, null, user));
        assertFalse(matcher.matches("tag=竞赛", notice, null, user));
        assertTrue(matcher.matches("category=教务通知", notice, null, user));
        assertFalse(matcher.matches("category=讲座活动", notice, null, user));
    }

    @Test
    void containsOperator() {
        assertTrue(matcher.matches("tag包含讲座", notice, null, user));
        assertTrue(matcher.matches("title contains 选课", notice, null, user));
        assertFalse(matcher.matches("title contains 招聘", notice, null, user));
    }

    @Test
    void multipleConditionsJoinedByAnd() {
        assertTrue(matcher.matches("tag=讲座 and grade=2023", notice, null, user));
        assertFalse(matcher.matches("tag=讲座 and grade=2022", notice, null, user));
        assertTrue(matcher.matches("tag=讲座 且 major=计算机科学与技术", notice, null, user));
    }

    @Test
    void booleanField() {
        assertTrue(matcher.matches("urgent=false", notice, null, user));
        assertFalse(matcher.matches("urgent=true", notice, null, user));
    }

    @Test
    void malformedConditionReturnsFalse() {
        assertFalse(matcher.matches("讲座", notice, null, user));
        assertFalse(matcher.matches("unknown=value", notice, null, user));
    }
}
