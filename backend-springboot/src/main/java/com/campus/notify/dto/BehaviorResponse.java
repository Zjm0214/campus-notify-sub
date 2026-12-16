package com.campus.notify.dto;

import com.campus.notify.entity.UserBehavior;

import java.time.LocalDateTime;

/** 用户行为响应 DTO */
public record BehaviorResponse(
        Long id,
        Long userId,
        Long noticeId,
        String type,
        Integer durationSeconds,
        LocalDateTime createdAt) {

    public static BehaviorResponse from(UserBehavior behavior) {
        if (behavior == null) {
            return null;
        }
        return new BehaviorResponse(behavior.getId(), behavior.getUserId(), behavior.getNoticeId(),
                behavior.getType(), behavior.getDurationSeconds(), behavior.getCreatedAt());
    }
}
