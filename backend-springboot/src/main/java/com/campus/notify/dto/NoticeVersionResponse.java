package com.campus.notify.dto;

import com.campus.notify.entity.NoticeVersion;

import java.time.LocalDateTime;

/** 公告版本响应 DTO */
public record NoticeVersionResponse(
        Long id,
        Long noticeId,
        Integer versionNo,
        String title,
        String content,
        Long editorId,
        String changeNote,
        LocalDateTime createdAt) {

    public static NoticeVersionResponse from(NoticeVersion version) {
        if (version == null) {
            return null;
        }
        return new NoticeVersionResponse(version.getId(), version.getNoticeId(), version.getVersionNo(),
                version.getTitle(), version.getContent(), version.getEditorId(), version.getChangeNote(),
                version.getCreatedAt());
    }
}
