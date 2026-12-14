package com.agent.service.domain.dto.eval;

import java.util.List;

/**
 * 黄金评测集中的单条测试用例定义（映射 eval-dataset.json）
 */
public record EvalCaseSpec(
        String id,
        String category,
        String categoryLabel,
        String title,
        String userId,
        List<EvalTurnStep> turns,
        EvalAssertionSpec assertions,
        String referenceAnswer
) {
}
