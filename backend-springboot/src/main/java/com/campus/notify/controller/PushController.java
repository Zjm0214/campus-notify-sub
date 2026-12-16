package com.campus.notify.controller;

import com.campus.notify.common.ApiResponse;
import com.campus.notify.dto.PushTaskResponse;
import com.campus.notify.service.PushService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/push")
@RequiredArgsConstructor
public class PushController {

    private final PushService pushService;

    @GetMapping("/tasks")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<List<PushTaskResponse>> tasks(@RequestParam(defaultValue = "200") int limit) {
        return ApiResponse.ok(pushService.tasks(limit).stream().map(PushTaskResponse::from).toList());
    }

    @PostMapping("/dispatch")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<Map<String, Object>> dispatch() {
        int sent = pushService.dispatchDue();
        return ApiResponse.ok(Map.of("sent", sent));
    }

    @GetMapping("/notifications")
    public ApiResponse<List<Map<String, Object>>> notifications() {
        return ApiResponse.ok(pushService.myNotifications());
    }

    @PostMapping("/notifications/{id}/read")
    public ApiResponse<Void> read(@PathVariable Long id) {
        pushService.markRead(id);
        return ApiResponse.ok();
    }
}
