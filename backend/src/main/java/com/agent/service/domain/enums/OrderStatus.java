package com.agent.service.domain.enums;

import lombok.Getter;

/**
 * 订单状态枚举
 */
@Getter
public enum OrderStatus {
    IN_TRANSIT("运输中"),
    SIGNED("已签收"),
    CANCELLED("已取消"),
    REFUNDED("已全额退款");

    private final String label;

    OrderStatus(String label) {
        this.label = label;
    }

}
