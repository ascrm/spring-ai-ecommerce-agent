package com.agent.service.domain.dto.eval;

/**
 * LLM-as-a-Judge 裁判语义打分结果（忠实度、帮助度与综合均分）
 */
public record LlmJudgeResult(
        int faithfulnessScore,
        int helpfulnessScore,
        double overallScore,
        String comment
) {
}
