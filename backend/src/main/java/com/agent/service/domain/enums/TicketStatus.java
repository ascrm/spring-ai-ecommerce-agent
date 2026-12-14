package com.agent.service.domain.enums;

import lombok.Getter;

/**
 * 售后退款工单审批状态枚举
 */
@Getter
public enum TicketStatus {
    AUTO_APPROVED("已自动通过"),
    PENDING_REVIEW("待人工审核"),
    APPROVED("人工已通过"),
    REJECTED("人工已驳回");

    private final String label;

    TicketStatus(String label) {
        this.label = label;
    }

}
