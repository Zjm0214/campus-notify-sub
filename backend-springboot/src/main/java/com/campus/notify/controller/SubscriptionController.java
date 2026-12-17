package com.campus.notify.controller;

import com.campus.notify.common.ApiResponse;
import com.campus.notify.dto.SubscriptionRequest;
import com.campus.notify.dto.SubscriptionResponse;
import com.campus.notify.dto.TagWeightRequest;
import com.campus.notify.security.SecurityUtils;
import com.campus.notify.service.SubscriptionService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/subscriptions")
@RequiredArgsConstructor
public class SubscriptionController {

    private final SubscriptionService subscriptionService;

    @GetMapping("/me")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<SubscriptionResponse> mine() {
        return ApiResponse.ok(SubscriptionResponse.from(subscriptionService.get(SecurityUtils.userId())));
    }

    @PutMapping("/me")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<SubscriptionResponse> save(@RequestBody SubscriptionRequest req) {
        return ApiResponse.ok(SubscriptionResponse.from(
                subscriptionService.save(SecurityUtils.userId(), req)));
    }

    /** 查询当前用户各兴趣标签权重 */
    @GetMapping("/me/tag-weights")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<Map<String, Integer>> tagWeights() {
        return ApiResponse.ok(subscriptionService.tagWeights(SecurityUtils.userId()));
    }

    /** 更新当前用户兴趣标签权重(0-5), 只保留已订阅标签 */
    @PutMapping("/me/tag-weights")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<Map<String, Integer>> saveTagWeights(@RequestBody TagWeightRequest req) {
        return ApiResponse.ok(subscriptionService.saveTagWeights(SecurityUtils.userId(), req.getWeights()));
    }
}
