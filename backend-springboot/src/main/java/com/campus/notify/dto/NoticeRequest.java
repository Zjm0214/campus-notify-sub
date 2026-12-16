package com.campus.notify.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** 公告创建/编辑请求 */
@Data
public class NoticeRequest {

    @NotBlank(message = "标题不能为空")
    @Size(max = 200, message = "标题不能超过 200 字")
    private String title;

    @NotBlank(message = "正文不能为空")
    private String content;

    private String category;

    private List<String> tags = new ArrayList<>();

    private List<String> targetGrades = new ArrayList<>();

    private List<String> targetMajors = new ArrayList<>();

    /** 格式 yyyy-MM-dd HH:mm:ss */
    private LocalDateTime deadline;

    private Boolean urgent = false;

    private String changeNote;
}
