package com.agent.service.domain.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 人工客服发送回复消息请求参数
 */
public record HumanReplyRequest(
        @NotBlank(message = "回复内容不能为空") String content
) {
}
