package com.campus.notify.controller;

import com.campus.notify.common.ApiResponse;
import com.campus.notify.service.StatsService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/stats")
@RequiredArgsConstructor
public class StatsController {

    private final StatsService statsService;

    /** 大屏聚合数据: 业务统计 + 模型指标 / PCA-LDA 坐标 / 消融实验 */
    @GetMapping("/dashboard")
    public ApiResponse<Map<String, Object>> dashboard() {
        return ApiResponse.ok(statsService.dashboard());
    }
}
