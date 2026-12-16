package com.campus.notify.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/** 行为埋点请求 */
@Data
public class BehaviorRequest {
    @NotNull(message = "noticeId 不能为空")
    private Long noticeId;

    /** CLICK / READ / FAVORITE / DISLIKE */
    @NotBlank(message = "行为类型不能为空")
    private String type;

    private Integer durationSeconds = 0;
}
