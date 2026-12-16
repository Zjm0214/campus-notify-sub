package com.campus.notify.dto;

import com.campus.notify.entity.PushTask;

import java.time.LocalDateTime;

/** 推送任务响应 DTO */
public record PushTaskResponse(
        Long id,
        Long noticeId,
        Long userId,
        String channel,
        String bizType,
        String status,
        LocalDateTime plannedAt,
        LocalDateTime sentAt,
        Integer mergeCount,
        Integer retryCount,
        String errorMsg,
        LocalDateTime createdAt) {

    public static PushTaskResponse from(PushTask task) {
        if (task == null) {
            return null;
        }
        return new PushTaskResponse(task.getId(), task.getNoticeId(), task.getUserId(), task.getChannel(),
                task.getBizType(), task.getStatus(), task.getPlannedAt(), task.getSentAt(),
                task.getMergeCount(), task.getRetryCount(), task.getErrorMsg(), task.getCreatedAt());
    }
}
