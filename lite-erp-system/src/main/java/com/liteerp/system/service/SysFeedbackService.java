package com.liteerp.system.service;

import com.liteerp.system.dto.FeedbackSaveRequest;
import com.liteerp.system.entity.SysFeedback;
import com.liteerp.system.mapper.SysFeedbackMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 意见反馈保存。租户、审计字段由拦截器与填充器自动处理。
 */
@Service
@RequiredArgsConstructor
public class SysFeedbackService {

    private final SysFeedbackMapper feedbackMapper;

    @Transactional(rollbackFor = Exception.class)
    public void save(FeedbackSaveRequest request) {
        SysFeedback feedback = new SysFeedback();
        feedback.setType(request.getType());
        feedback.setContent(request.getContent());
        feedback.setContact(request.getContact());
        feedback.setStatus(0);
        feedbackMapper.insert(feedback);
    }
}
