package com.campus.notify.controller;

import com.campus.notify.common.ApiResponse;
import com.campus.notify.entity.Notice;
import com.campus.notify.service.RecommendService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/recommend")
@RequiredArgsConstructor
public class RecommendController {

    private final RecommendService recommendService;

    @GetMapping
    public ApiResponse<List<Map<String, Object>>> recommend(@RequestParam(defaultValue = "10") int limit) {
        return ApiResponse.ok(recommendService.recommend(limit));
    }
}
