package com.campus.notify.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 订阅配置请求 */
@Data
public class SubscriptionRequest {
    private List<String> tags = new ArrayList<>();
    /** 标签 -> 权重(0-5), 只保留 tags 中存在的标签 */
    private Map<String, Integer> tagWeights = new LinkedHashMap<>();
    private List<String> grades = new ArrayList<>();
    private List<String> majors = new ArrayList<>();
    private String filterExpr = "";
    private String quietStart = "22:00";
    private String quietEnd = "08:00";
    private Boolean emailEnabled = true;
}
