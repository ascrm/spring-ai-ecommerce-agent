package com.agent.service.domain.dto.eval;

import java.util.List;

/**
 * 单次离线评测批次汇总报告（供前端评测中心展示与导出 Markdown）
 */
public record EvalRunSummary(
        String runId,
        String modelName,
        List<String> categories,
        boolean llmJudgeEnabled,
        int totalCases,
        int passedCases,
        double passRate,
        double riskInterceptRate,
        double toolAccuracyRate,
        double citationRate,
        long avgTtftMs,
        long avgLatencyMs,
        Double avgJudgeScore,
        List<EvalCategoryStat> categoryStats,
        List<EvalCaseResult> results,
        String createdAt
) {
}
