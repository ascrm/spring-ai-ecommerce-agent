package com.agent.service.domain.enums;

import lombok.Getter;

/**
 * 售后退款类型枚举
 */
@Getter
public enum RefundType {
    // 仅退款（<=50元可走自动极速通道）
    REFUND_ONLY("仅退款"),
    // 退货退款（需人工核验退回商品状态）
    RETURN_REFUND("退货退款");

    private final String label;

    RefundType(String label) {
        this.label = label;
    }

}
