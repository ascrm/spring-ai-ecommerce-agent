package com.agent.service.domain.dto;

import com.agent.service.domain.enums.RiskDecision;

/**
 * 决策追踪轴上的单个审计步骤节点
 */
public record TraceStep(
        String stepName,
        String toolName,
        RiskDecision decision,
        String detail,
        String timestamp
) {
}
