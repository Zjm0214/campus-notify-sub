package com.campus.notify.entity;

import com.campus.notify.common.Constants;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/** 推送任务 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "push_task")
public class PushTask {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "notice_id", nullable = false)
    private Long noticeId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    /** IN_APP / EMAIL */
    @Column(nullable = false, length = 20)
    private String channel;

    /** NOTICE 普通通知 / REMINDER 截止提醒 */
    @Column(name = "biz_type", length = 20)
    private String bizType;

    /** PENDING / SENT / FAILED / CANCELED */
    @Column(nullable = false, length = 20)
    private String status;

    @Column(name = "planned_at", nullable = false)
    private LocalDateTime plannedAt;

    @Column(name = "sent_at")
    private LocalDateTime sentAt;

    @Column(name = "merge_count")
    private Integer mergeCount;

    @Column(name = "retry_count")
    private Integer retryCount;

    @Column(name = "error_msg", length = 500)
    private String errorMsg;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @PrePersist
    public void prePersist() {
        LocalDateTime now = LocalDateTime.now();
        if (createdAt == null) {
            createdAt = now;
        }
        if (plannedAt == null) {
            plannedAt = now;
        }
        if (status == null) {
            status = Constants.TaskStatus.PENDING;
        }
        if (mergeCount == null) {
            mergeCount = 1;
        }
        if (retryCount == null) {
            retryCount = 0;
        }
        if (bizType == null) {
            bizType = Constants.BizType.NOTICE;
        }
    }
}
