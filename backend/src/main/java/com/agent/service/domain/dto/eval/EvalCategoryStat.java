package com.agent.service.domain.dto.eval;

/**
 * 按评测维度分组统计的通过率指标
 */
public record EvalCategoryStat(
        String category,
        String categoryLabel,
        int total,
        int passed,
        double passRate
) {
}
