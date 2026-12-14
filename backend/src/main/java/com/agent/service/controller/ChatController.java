package com.agent.service.controller;

import com.agent.service.domain.dto.ChatRequest;
import com.agent.service.service.AgentOrchestratorService;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * 消费者智能客服流式对话控制器
 */
@RestController
@RequestMapping("/api/chat")
@RequiredArgsConstructor
public class ChatController {

    private final AgentOrchestratorService orchestratorService;

    /**
     * 发起一轮 SSE 流式对话（实时推送阶段进度 stage、流式文本 token、决策追踪 trace 等事件）
     */
    @PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamChat(@Valid @RequestBody ChatRequest request, HttpServletResponse response) {
        // 禁用响应缓冲，确保 SSE 分片能实时刷新到前端
        response.setHeader("Cache-Control", "no-cache");
        response.setHeader("X-Accel-Buffering", "no");
        return orchestratorService.streamChat(request);
    }
}
