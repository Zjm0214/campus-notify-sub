package com.campus.notify.dto;

import com.campus.notify.common.TagWeights;
import com.campus.notify.entity.Subscription;

import java.time.LocalDateTime;
import java.util.Map;

/** 订阅配置响应 DTO */
public record SubscriptionResponse(
        Long id,
        Long userId,
        String tags,
        Map<String, Integer> tagWeights,
        String grades,
        String majors,
        String filterExpr,
        String quietStart,
        String quietEnd,
        Boolean emailEnabled,
        LocalDateTime updatedAt) {

    public static SubscriptionResponse from(Subscription sub) {
        if (sub == null) {
            return null;
        }
        return new SubscriptionResponse(sub.getId(), sub.getUserId(), sub.getTags(),
                TagWeights.parse(sub.getTagWeights()), sub.getGrades(),
                sub.getMajors(), sub.getFilterExpr(), sub.getQuietStart(), sub.getQuietEnd(),
                sub.getEmailEnabled(), sub.getUpdatedAt());
    }
}
