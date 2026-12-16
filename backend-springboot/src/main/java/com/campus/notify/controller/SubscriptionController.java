package com.campus.notify.controller;

import com.campus.notify.common.ApiResponse;
import com.campus.notify.dto.SubscriptionRequest;
import com.campus.notify.dto.SubscriptionResponse;
import com.campus.notify.security.SecurityUtils;
import com.campus.notify.service.SubscriptionService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/subscriptions")
@RequiredArgsConstructor
public class SubscriptionController {

    private final SubscriptionService subscriptionService;

    @GetMapping("/me")
    public ApiResponse<SubscriptionResponse> mine() {
        return ApiResponse.ok(SubscriptionResponse.from(subscriptionService.get(SecurityUtils.userId())));
    }

    @PutMapping("/me")
    public ApiResponse<SubscriptionResponse> save(@RequestBody SubscriptionRequest req) {
        return ApiResponse.ok(SubscriptionResponse.from(
                subscriptionService.save(SecurityUtils.userId(), req)));
    }
}
