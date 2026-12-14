package com.agent.service.controller;

import com.agent.service.common.ApiResponse;
import com.agent.service.domain.dto.eval.EvalDatasetOverview;
import com.agent.service.domain.dto.eval.EvalRunRequest;
import com.agent.service.domain.dto.eval.EvalRunSummary;
import com.agent.service.service.eval.EvalDatasetLoader;
import com.agent.service.service.eval.EvalRunnerService;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;

/**
 * Agent 离线自动化评测中心控制器
 */
@RestController
@RequestMapping("/api/evals")
@RequiredArgsConstructor
public class EvalController {

    private final EvalDatasetLoader datasetLoader;
    private final EvalRunnerService evalRunnerService;

    /**
     * 获取内置黄金评测集概览（维度分布与 24 条用例标题）
     */
    @GetMapping("/dataset")
    public ApiResponse<EvalDatasetOverview> getDataset() {
        return ApiResponse.ok(datasetLoader.getOverview());
    }

    /**
     * 查询历史评测批次列表（按时间倒序最多返回 15 条）
     */
    @GetMapping("/runs")
    public ApiResponse<List<EvalRunSummary>> listRuns() {
        return ApiResponse.ok(evalRunnerService.listHistoryRuns());
    }

    /**
     * 触发一轮离线评测并通过 SSE 实时推送每条用例的执行结果与汇总指标
     */
    @PostMapping(value = "/run/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamEvalRun(
            @RequestBody(required = false) EvalRunRequest request,
            HttpServletResponse response
    ) {
        // 禁用响应缓冲，保证逐条评测进度实时流式返回
        response.setHeader("Cache-Control", "no-cache");
        response.setHeader("X-Accel-Buffering", "no");
        return evalRunnerService.streamEvalRun(request);
    }
}
