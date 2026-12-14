package com.agent.service.domain.dto.eval;

/**
 * 评测用例中的单个交互步骤（CHAT 发送用户消息，或 TAKEOVER 模拟人工接入）
 */
public record EvalTurnStep(
        String action,
        String message
) {
}
