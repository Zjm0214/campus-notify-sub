package com.campus.notify.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/** 订阅配置请求 */
@Data
public class SubscriptionRequest {
    private List<String> tags = new ArrayList<>();
    private List<String> grades = new ArrayList<>();
    private List<String> majors = new ArrayList<>();
    private String filterExpr = "";
    private String quietStart = "22:00";
    private String quietEnd = "08:00";
    private Boolean emailEnabled = true;
}
