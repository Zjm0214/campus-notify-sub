package com.campus.notify.dto;

import lombok.Data;

import java.util.LinkedHashMap;
import java.util.Map;

/** 标签权重更新请求: 标签 -> 权重(0-5) */
@Data
public class TagWeightRequest {
    private Map<String, Integer> weights = new LinkedHashMap<>();
}
