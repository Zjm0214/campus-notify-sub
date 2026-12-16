package com.campus.notify.controller;

import com.campus.notify.common.ApiResponse;
import com.campus.notify.common.PageResult;
import com.campus.notify.dto.NoticeRequest;
import com.campus.notify.dto.NoticeResponse;
import com.campus.notify.dto.NoticeVersionResponse;
import com.campus.notify.dto.ReviewRequest;
import com.campus.notify.entity.Notice;
import com.campus.notify.service.NoticeService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/notices")
@RequiredArgsConstructor
public class NoticeController {

    private final NoticeService noticeService;

    @GetMapping
    public ApiResponse<PageResult<NoticeResponse>> page(@RequestParam(defaultValue = "1") int page,
                                                        @RequestParam(defaultValue = "10") int size,
                                                        @RequestParam(required = false) String status,
                                                        @RequestParam(required = false) String category,
                                                        @RequestParam(required = false) String keyword) {
        Page<Notice> result = noticeService.page(page, size, status, category, keyword);
        List<NoticeResponse> list = result.getContent().stream().map(NoticeResponse::from).toList();
        return ApiResponse.ok(new PageResult<>(list, result.getTotalElements(), page, size));
    }

    @GetMapping("/pending")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<List<NoticeResponse>> pending() {
        return ApiResponse.ok(noticeService.pending().stream().map(NoticeResponse::from).toList());
    }

    @GetMapping("/favorites")
    public ApiResponse<List<NoticeResponse>> favorites() {
        return ApiResponse.ok(noticeService.favorites().stream().map(NoticeResponse::from).toList());
    }

    @GetMapping("/search")
    public ApiResponse<List<NoticeResponse>> search(@RequestParam("q") String query,
                                                    @RequestParam(defaultValue = "10") int limit) {
        return ApiResponse.ok(noticeService.semanticSearch(query, limit).stream()
                .map(NoticeResponse::from).toList());
    }

    @GetMapping("/{id}")
    public ApiResponse<Map<String, Object>> detail(@PathVariable Long id) {
        return ApiResponse.ok(noticeService.detail(id));
    }

    @GetMapping("/{id}/versions")
    public ApiResponse<List<NoticeVersionResponse>> versions(@PathVariable Long id) {
        return ApiResponse.ok(noticeService.versions(id).stream().map(NoticeVersionResponse::from).toList());
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('PUBLISHER','ADMIN')")
    public ApiResponse<NoticeResponse> create(@Valid @RequestBody NoticeRequest req) {
        return ApiResponse.ok(NoticeResponse.from(noticeService.create(req)));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('PUBLISHER','ADMIN')")
    public ApiResponse<NoticeResponse> update(@PathVariable Long id, @Valid @RequestBody NoticeRequest req) {
        return ApiResponse.ok(NoticeResponse.from(noticeService.update(id, req)));
    }

    @PostMapping("/{id}/submit")
    @PreAuthorize("hasAnyRole('PUBLISHER','ADMIN')")
    public ApiResponse<NoticeResponse> submit(@PathVariable Long id) {
        return ApiResponse.ok(NoticeResponse.from(noticeService.submit(id)));
    }

    /** 撤回: 审核中/已发布的公告回到草稿, 对应 update 提示的"请先撤回" */
    @PostMapping("/{id}/withdraw")
    @PreAuthorize("hasAnyRole('PUBLISHER','ADMIN')")
    public ApiResponse<NoticeResponse> withdraw(@PathVariable Long id) {
        return ApiResponse.ok(NoticeResponse.from(noticeService.withdraw(id)));
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<NoticeResponse> approve(@PathVariable Long id,
                                               @RequestBody(required = false) ReviewRequest req) {
        return ApiResponse.ok(NoticeResponse.from(noticeService.approve(id, req == null ? "" : req.getComment())));
    }

    @PostMapping("/{id}/reject")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<NoticeResponse> reject(@PathVariable Long id,
                                              @RequestBody(required = false) ReviewRequest req) {
        return ApiResponse.ok(NoticeResponse.from(noticeService.reject(id,
                req == null ? "不符合发布规范" : req.getComment())));
    }

    @PostMapping("/{id}/favorite")
    public ApiResponse<Boolean> favorite(@PathVariable Long id) {
        return ApiResponse.ok(noticeService.toggleFavorite(id));
    }
}
