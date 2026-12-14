package com.agent.service.domain.dto.eval;

import java.util.List;

/**
 * 发起离线评测任务的请求参数
 */
public record EvalRunRequest(
        List<String> categories,
        boolean enableLlmJudge
) {
}
