package com.liteerp.system.controller;

import com.liteerp.common.api.Result;
import com.liteerp.system.dto.FeedbackSaveRequest;
import com.liteerp.system.service.SysFeedbackService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 意见反馈。所有登录用户可提交，不加权限码，也不写审计日志（低频但会刷屏）。
 */
@Tag(name = "46-意见反馈")
@RestController
@RequestMapping("/api/system/feedback")
@RequiredArgsConstructor
public class SysFeedbackController {

    private final SysFeedbackService feedbackService;

    @Operation(summary = "提交意见反馈")
    @PostMapping
    public Result<Void> save(@Valid @RequestBody FeedbackSaveRequest request) {
        feedbackService.save(request);
        return Result.ok();
    }
}
