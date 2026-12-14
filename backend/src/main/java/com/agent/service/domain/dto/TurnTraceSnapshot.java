package com.agent.service.domain.dto;

import com.agent.service.domain.enums.SessionStatus;

import java.util.List;
import java.util.Map;

/**
 * 单轮对话决策透视完整快照（通过 SSE trace 事件推送并持久化）
 */
public record TurnTraceSnapshot(
        String sessionId,
        SessionStatus sessionStatus,
        String intent,
        Map<String, String> extractedSlots,
        List<TraceStep> steps,
        HandoffSummary handoffSummary,
        long latencyMs,
        ServiceMetrics metrics
) {
}
