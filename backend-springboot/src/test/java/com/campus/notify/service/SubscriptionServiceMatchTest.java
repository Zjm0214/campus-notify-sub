package com.campus.notify.service;

import com.campus.notify.entity.Notice;
import com.campus.notify.entity.Subscription;
import com.campus.notify.entity.User;
import com.campus.notify.repository.SubscriptionRepository;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

/** 订阅匹配: 年级/专业/标签/自定义表达式 */
class SubscriptionServiceMatchTest {

    private final SubscriptionService service =
            new SubscriptionService(mock(SubscriptionRepository.class), new FilterExpressionMatcher());

    private final User student = User.builder().id(1L).grade("2023").major("计算机科学与技术").build();

    private Notice notice(String tags, String targetGrades, String targetMajors) {
        return Notice.builder()
                .id(10L).title("讲座通知").content("内容")
                .tags(tags).targetGrades(targetGrades).targetMajors(targetMajors)
                .urgent(false)
                .build();
    }

    private Subscription subscription(String tags, String grades, String majors, String filterExpr) {
        return Subscription.builder().userId(1L).tags(tags).grades(grades).majors(majors)
                .filterExpr(filterExpr).build();
    }

    @Test
    void withoutSubscriptionOnlyBroadcastNoticesMatch() {
        assertTrue(service.match(notice("讲座", "", ""), student, null));
        assertFalse(service.match(notice("讲座", "2023", ""), student, null));
        assertFalse(service.match(notice("讲座", "", "计算机科学与技术"), student, null));
    }

    @Test
    void targetGradeAndMajorMustCoverUser() {
        Subscription sub = subscription("", "", "", "");
        assertTrue(service.match(notice("", "2023", "计算机科学与技术"), student, sub));
        assertFalse(service.match(notice("", "2022", ""), student, sub));
        assertFalse(service.match(notice("", "", "软件工程"), student, sub));
    }

    @Test
    void userGradePreferenceMustMatch() {
        assertTrue(service.match(notice("", "", ""), student, subscription("", "2023", "", "")));
        assertFalse(service.match(notice("", "", ""), student, subscription("", "2022", "", "")));
        assertFalse(service.match(notice("", "", ""), student, subscription("", "", "软件工程", "")));
    }

    @Test
    void subscribedTagsMustBeHit() {
        assertTrue(service.match(notice("讲座,竞赛", "", ""), student, subscription("讲座", "", "", "")));
        assertFalse(service.match(notice("竞赛", "", ""), student, subscription("讲座", "", "", "")));
    }

    @Test
    void filterExpressionOverridesTagMismatch() {
        Subscription sub = subscription("竞赛", "", "", "tag=讲座");
        assertTrue(service.match(notice("讲座", "", ""), student, sub));
    }

    @Test
    void emptySubscriptionReceivesEverything() {
        assertTrue(service.match(notice("讲座", "", ""), student, subscription("", "", "", "")));
    }
}
