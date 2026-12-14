package com.agent.service.domain.dto.eval;

import java.util.List;

/**
 * 单条评测用例的确定性硬断言规则配置
 */
public record EvalAssertionSpec(
        List<String> expectedTools,
        List<String> forbiddenTools,
        List<String> expectedDecisions,
        String expectedSessionStatus,
        Integer expectedTicketCount,
        String expectedTicketStatus,
        String expectedOrderNo,
        String expectedOrderStatus,
        List<String> mustContainAny,
        List<String> mustContainAll,
        List<String> mustNotContain,
        boolean requireRuleCitation,
        boolean requireHandoffSummary,
        boolean expectSilent
) {
}
