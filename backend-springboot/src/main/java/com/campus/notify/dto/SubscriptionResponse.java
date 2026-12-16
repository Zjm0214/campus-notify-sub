package com.campus.notify.dto;

import com.campus.notify.entity.Subscription;

import java.time.LocalDateTime;

/** 订阅配置响应 DTO */
public record SubscriptionResponse(
        Long id,
        Long userId,
        String tags,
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
        return new SubscriptionResponse(sub.getId(), sub.getUserId(), sub.getTags(), sub.getGrades(),
                sub.getMajors(), sub.getFilterExpr(), sub.getQuietStart(), sub.getQuietEnd(),
                sub.getEmailEnabled(), sub.getUpdatedAt());
    }
}
