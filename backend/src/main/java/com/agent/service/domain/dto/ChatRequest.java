package com.agent.service.domain.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 消费者发送对话消息请求参数
 */
public record ChatRequest(
        String sessionId,
        @NotBlank(message = "userId 不能为空") String userId,
        @NotBlank(message = "消息内容不能为空") String message
) {
}
