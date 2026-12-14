package com.agent.service.domain.dto.eval;

import java.util.List;

/**
 * 单条用例评测执行完成后的结果明细
 */
public record EvalCaseResult(
        String caseId,
        String category,
        String categoryLabel,
        String title,
        boolean passed,
        long ttftMs,
        long totalLatencyMs,
        String actualReply,
        String actualSessionStatus,
        List<String> invokedTools,
        List<String> decisions,
        List<EvalAssertionResult> assertions,
        LlmJudgeResult judgeResult,
        String errorMessage
) {
}
