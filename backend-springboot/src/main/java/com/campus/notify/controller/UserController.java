package com.campus.notify.controller;

import com.campus.notify.common.ApiResponse;
import com.campus.notify.dto.UserResponse;
import com.campus.notify.service.AiClientService;
import com.campus.notify.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;
    private final AiClientService aiClientService;

    @GetMapping("/api/users")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<List<UserResponse>> list() {
        return ApiResponse.ok(userService.list().stream().map(UserResponse::from).toList());
    }

    @PutMapping("/api/users/{id}/role")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<UserResponse> updateRole(@PathVariable Long id, @RequestParam String role) {
        return ApiResponse.ok(UserResponse.from(userService.updateRole(id, role)));
    }

    /** 公开健康检查: 后端 + AI 服务状态 */
    @GetMapping("/api/health")
    public ApiResponse<Map<String, Object>> health() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("status", "UP");
        m.put("aiOnline", aiClientService.healthy());
        return ApiResponse.ok(m);
    }
}
