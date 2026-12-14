package com.agent.service.domain.dto;

/**
 * 决策透视面板展示的服务效率与风控统计指标
 */
public record ServiceMetrics(
        int totalAiTurns,
        long avgLatencyMs,
        long autoApprovedTickets,
        long pendingReviewTickets,
        long blockedRiskCount
) {
}
