package com.agent.service.domain.enums;

import lombok.Getter;

/**
 * 人机协同会话四态生命周期枚举
 */
@Getter
public enum SessionStatus {
    AI_HANDLING("AI 接待中"),
    QUEUED_FOR_HUMAN("排队待接入"),
    HUMAN_HANDLING("人工接管中"),
    CLOSED("服务已结束");

    private final String label;

    SessionStatus(String label) {
        this.label = label;
    }

}
