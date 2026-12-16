package com.campus.notify.dto;

import com.campus.notify.entity.OperationLog;

import java.time.LocalDateTime;

/** 操作日志响应 DTO */
public record OperationLogResponse(
        Long id,
        Long userId,
        String username,
        String action,
        String targetType,
        Long targetId,
        String detail,
        String ip,
        LocalDateTime createdAt) {

    public static OperationLogResponse from(OperationLog log) {
        if (log == null) {
            return null;
        }
        return new OperationLogResponse(log.getId(), log.getUserId(), log.getUsername(), log.getAction(),
                log.getTargetType(), log.getTargetId(), log.getDetail(), log.getIp(), log.getCreatedAt());
    }
}
