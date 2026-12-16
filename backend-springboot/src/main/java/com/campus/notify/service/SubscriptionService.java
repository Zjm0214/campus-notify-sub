package com.campus.notify.service;

import com.campus.notify.dto.SubscriptionRequest;
import com.campus.notify.entity.Notice;
import com.campus.notify.entity.Subscription;
import com.campus.notify.entity.User;
import com.campus.notify.repository.SubscriptionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/** 显式订阅配置与匹配 */
@Service
@RequiredArgsConstructor
public class SubscriptionService {

    private final SubscriptionRepository subscriptionRepository;
    private final FilterExpressionMatcher filterMatcher;

    public Subscription get(Long userId) {
        return subscriptionRepository.findByUserId(userId).orElseGet(() ->
                Subscription.builder()
                        .userId(userId).tags("").grades("").majors("").filterExpr("")
                        .quietStart("22:00").quietEnd("08:00").emailEnabled(true)
                        .build());
    }

    public Subscription save(Long userId, SubscriptionRequest req) {
        Subscription sub = subscriptionRepository.findByUserId(userId).orElseGet(() ->
                Subscription.builder().userId(userId).build());
        sub.setTags(String.join(",", req.getTags()));
        sub.setGrades(String.join(",", req.getGrades()));
        sub.setMajors(String.join(",", req.getMajors()));
        sub.setFilterExpr(req.getFilterExpr() == null ? "" : req.getFilterExpr());
        sub.setQuietStart(req.getQuietStart());
        sub.setQuietEnd(req.getQuietEnd());
        sub.setEmailEnabled(req.getEmailEnabled());
        return subscriptionRepository.save(sub);
    }

    /**
     * 判断公告是否命中用户订阅:
     * 1. 公告受众(年级/专业)必须覆盖该用户;
     * 2. 命中了自定义筛选表达式则直接通过;
     * 3. 用户勾选了标签时必须命中标签;
     * 4. 用户未限制年级/专业偏好, 或公告未设置限制时视为可推送。
     */
    public boolean match(Notice notice, User user, Subscription sub) {
        if (sub == null) {
            // 没有订阅配置的学生只接收"面向全体"的公告
            return isBlank(notice.getTargetGrades()) && isBlank(notice.getTargetMajors());
        }
        if (!isBlank(notice.getTargetGrades())
                && !FilterExpressionMatcher.splitCsv(notice.getTargetGrades()).contains(user.getGrade())) {
            return false;
        }
        if (!isBlank(notice.getTargetMajors())
                && FilterExpressionMatcher.splitCsv(notice.getTargetMajors()).stream()
                .noneMatch(m -> m.equals(user.getMajor()))) {
            return false;
        }
        // 用户的年级/专业偏好: 与自己的画像不符时不推送
        if (!isBlank(sub.getGrades()) && !FilterExpressionMatcher.splitCsv(sub.getGrades()).contains(user.getGrade())) {
            return false;
        }
        if (!isBlank(sub.getMajors()) && !FilterExpressionMatcher.splitCsv(sub.getMajors()).contains(user.getMajor())) {
            return false;
        }
        boolean filterHit = filterMatcher.matches(sub.getFilterExpr(), notice, sub, user);
        List<String> subTags = FilterExpressionMatcher.splitCsv(sub.getTags());
        List<String> noticeTags = FilterExpressionMatcher.splitCsv(notice.getTags());
        if (filterHit) {
            return true;
        }
        if (!subTags.isEmpty()) {
            return noticeTags.stream().anyMatch(subTags::contains);
        }
        return true;
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
