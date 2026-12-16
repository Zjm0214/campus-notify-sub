package com.campus.notify.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/** 用户订阅配置(显式订阅) */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "subscription")
public class Subscription {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false, unique = true)
    private Long userId;

    /** 逗号分隔标签 */
    @Column(length = 255)
    private String tags;

    @Column(length = 200)
    private String grades;

    @Column(length = 300)
    private String majors;

    /** 自定义筛选表达式, 如 tag=讲座 and grade=2023 */
    @Column(name = "filter_expr", length = 500)
    private String filterExpr;

    @Column(name = "quiet_start", length = 10)
    private String quietStart;

    @Column(name = "quiet_end", length = 10)
    private String quietEnd;

    @Column(name = "email_enabled")
    private Boolean emailEnabled;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @PrePersist
    @PreUpdate
    public void touch() {
        updatedAt = LocalDateTime.now();
        if (quietStart == null) {
            quietStart = "22:00";
        }
        if (quietEnd == null) {
            quietEnd = "08:00";
        }
        if (emailEnabled == null) {
            emailEnabled = true;
        }
    }
}
