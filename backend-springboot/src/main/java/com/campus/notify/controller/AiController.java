package com.campus.notify.controller;

import com.campus.notify.common.ApiResponse;
import com.campus.notify.dto.OperationLogResponse;
import com.campus.notify.service.AiClientService;
import com.campus.notify.service.NoticeService;
import com.campus.notify.service.OperationLogService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequiredArgsConstructor
public class AiController {

    private final AiClientService aiClientService;
    private final NoticeService noticeService;
    private final OperationLogService logService;

    /** AI 解析预览: 供发布员和 PyQt 审核客户端使用 */
    @PostMapping("/api/ai/preview")
    @PreAuthorize("hasAnyRole('PUBLISHER','ADMIN')")
    public ApiResponse<Map<String, Object>> preview(@RequestBody Map<String, String> body) {
        Map<String, Object> result = aiClientService.predict(
                body.getOrDefault("title", ""), body.getOrDefault("content", ""));
        if (result == null) {
            return ApiResponse.fail(503, "AI 服务不可用, 请先启动 ai-service-python");
        }
        return ApiResponse.ok(result);
    }

    /** 重复通知检测 */
    @PostMapping("/api/ai/duplicate")
    @PreAuthorize("hasAnyRole('PUBLISHER','ADMIN')")
    public ApiResponse<Map<String, Object>> duplicate(@RequestBody Map<String, Object> body) {
        Long excludeId = body.get("excludeId") instanceof Number n ? n.longValue() : null;
        return ApiResponse.ok(noticeService.duplicateCheck(
                String.valueOf(body.getOrDefault("title", "")),
                String.valueOf(body.getOrDefault("content", "")), excludeId));
    }

    @GetMapping("/api/ai/health")
    public ApiResponse<Map<String, Object>> health() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("online", aiClientService.healthy());
        return ApiResponse.ok(m);
    }

    @GetMapping("/api/logs")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<Page<OperationLogResponse>> logs(@RequestParam(defaultValue = "1") int page,
                                                        @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(logService.page(page, size).map(OperationLogResponse::from));
    }
}
