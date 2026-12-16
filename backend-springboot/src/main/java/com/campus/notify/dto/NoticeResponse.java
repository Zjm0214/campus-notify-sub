package com.campus.notify.dto;

import com.campus.notify.entity.Notice;

import java.time.LocalDateTime;

/** 公告响应 DTO, 避免直接暴露持久化实体 */
public record NoticeResponse(
        Long id,
        String title,
        String content,
        String category,
        String tags,
        String targetGrades,
        String targetMajors,
        String status,
        Long publisherId,
        Boolean urgent,
        LocalDateTime deadline,
        String summary,
        String aiCategory,
        Double aiConfidence,
        Double aiImportance,
        String targetAudience,
        String rejectReason,
        Integer viewCount,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        LocalDateTime approvedAt) {

    public static NoticeResponse from(Notice notice) {
        if (notice == null) {
            return null;
        }
        return new NoticeResponse(
                notice.getId(), notice.getTitle(), notice.getContent(), notice.getCategory(),
                notice.getTags(), notice.getTargetGrades(), notice.getTargetMajors(), notice.getStatus(),
                notice.getPublisherId(), notice.getUrgent(), notice.getDeadline(), notice.getSummary(),
                notice.getAiCategory(), notice.getAiConfidence(), notice.getAiImportance(),
                notice.getTargetAudience(), notice.getRejectReason(), notice.getViewCount(),
                notice.getCreatedAt(), notice.getUpdatedAt(), notice.getApprovedAt());
    }
}
