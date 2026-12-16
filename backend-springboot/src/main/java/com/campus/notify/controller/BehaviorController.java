package com.campus.notify.controller;

import com.campus.notify.common.ApiResponse;
import com.campus.notify.dto.BehaviorRequest;
import com.campus.notify.dto.BehaviorResponse;
import com.campus.notify.dto.TagResponse;
import com.campus.notify.repository.TagRepository;
import com.campus.notify.service.BehaviorService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
public class BehaviorController {

    private final BehaviorService behaviorService;
    private final TagRepository tagRepository;

    @PostMapping("/api/behaviors")
    public ApiResponse<Void> record(@Valid @RequestBody BehaviorRequest req) {
        behaviorService.record(req);
        return ApiResponse.ok();
    }

    @GetMapping("/api/behaviors/me")
    public ApiResponse<List<BehaviorResponse>> mine() {
        return ApiResponse.ok(behaviorService.myBehaviors().stream().map(BehaviorResponse::from).toList());
    }

    @GetMapping("/api/tags")
    public ApiResponse<List<TagResponse>> tags() {
        return ApiResponse.ok(tagRepository.findAllByOrderByIdAsc().stream().map(TagResponse::from).toList());
    }
}
