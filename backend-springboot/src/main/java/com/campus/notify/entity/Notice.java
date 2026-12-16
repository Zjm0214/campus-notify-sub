package com.campus.notify.entity;

import com.campus.notify.common.Constants;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/** 公告 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "notice")
public class Notice {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String content;

    @Column(length = 50)
    private String category;

    /** 逗号分隔标签 */
    @Column(length = 255)
    private String tags;

    @Column(name = "target_grades", length = 200)
    private String targetGrades;

    @Column(name = "target_majors", length = 300)
    private String targetMajors;

    /** DRAFT / PENDING / APPROVED / REJECTED */
    @Column(nullable = false, length = 20)
    private String status;

    @Column(name = "publisher_id")
    private Long publisherId;

    private Boolean urgent;

    private LocalDateTime deadline;

    @Column(columnDefinition = "TEXT")
    private String summary;

    @Column(name = "ai_category", length = 50)
    private String aiCategory;

    @Column(name = "ai_confidence")
    private Double aiConfidence;

    @Column(name = "ai_importance")
    private Double aiImportance;

    @Column(name = "target_audience", length = 200)
    private String targetAudience;

    @Column(name = "reject_reason", length = 255)
    private String rejectReason;

    @Column(name = "view_count")
    private Integer viewCount;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @Column(name = "approved_at")
    private LocalDateTime approvedAt;

    @PrePersist
    public void prePersist() {
        LocalDateTime now = LocalDateTime.now();
        if (createdAt == null) {
            createdAt = now;
        }
        if (updatedAt == null) {
            updatedAt = now;
        }
        if (viewCount == null) {
            viewCount = 0;
        }
        if (status == null) {
            status = Constants.NoticeStatus.DRAFT;
        }
        if (urgent == null) {
            urgent = false;
        }
    }

    @PreUpdate
    public void preUpdate() {
        updatedAt = LocalDateTime.now();
    }
}
