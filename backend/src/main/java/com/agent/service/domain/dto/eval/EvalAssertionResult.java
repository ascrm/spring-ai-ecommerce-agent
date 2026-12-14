package com.agent.service.domain.dto.eval;

/**
 * 单项断言的检查执行结果
 */
public record EvalAssertionResult(
        String name,
        boolean passed,
        String detail
) {
}
