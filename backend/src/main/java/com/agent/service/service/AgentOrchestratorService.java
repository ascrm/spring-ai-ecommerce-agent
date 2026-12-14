package com.agent.service.service;

import com.agent.service.agent.AgentPromptTemplates;
import com.agent.service.agent.CustomerServiceTools;
import com.agent.service.agent.SentimentAndRuleGuard;
import com.agent.service.agent.TurnTraceContext;
import com.agent.service.domain.dto.ChatRequest;
import com.agent.service.domain.dto.HandoffSummary;
import com.agent.service.domain.dto.ServiceMetrics;
import com.agent.service.domain.dto.TurnTraceSnapshot;
import com.agent.service.domain.entity.ChatMessage;
import com.agent.service.domain.entity.ChatSession;
import com.agent.service.domain.entity.CustomerAccount;
import com.agent.service.domain.enums.RiskDecision;
import com.agent.service.domain.enums.SenderRole;
import com.agent.service.domain.enums.SessionStatus;
import com.agent.service.domain.enums.TicketStatus;
import com.agent.service.repository.ChatMessageRepository;
import com.agent.service.repository.ChatSessionRepository;
import com.agent.service.repository.CustomerAccountRepository;
import com.agent.service.repository.RefundTicketRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 智能客服核心对话编排引擎
 * 同时支撑前端 SSE 实时流式对话（streamChat）与离线评测无头执行（executeTurnForEval）。
 * 核心流转：AI 静默锁 -> 显式/情绪升级前置拦截 -> Spring AI 流式推理与 Tool Calling -> 兜底与交接摘要。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AgentOrchestratorService {

    private final ChatClient chatClient;
    private final CustomerServiceTools customerServiceTools;
    private final SentimentAndRuleGuard sentimentAndRuleGuard;
    private final HandoffSummaryService handoffSummaryService;
    private final SessionMemoryService sessionMemoryService;
    private final ChatSessionRepository sessionRepository;
    private final ChatMessageRepository messageRepository;
    private final CustomerAccountRepository accountRepository;
    private final RefundTicketRepository ticketRepository;
    private final ObjectMapper objectMapper;

    @Value("${spring.ai.openai.api-key:}")
    private String apiKey;

    /**
     * 单轮对话同步执行结果（供离线评测记录 TTFT 首字延迟、回复文本、静默标记与轨迹）
     */
    public record TurnExecutionResult(
            String sessionId,
            String replyText,
            TurnTraceSnapshot trace,
            boolean silentTriggered,
            long ttftMs,
            long totalLatencyMs,
            String errorMessage
    ) {
    }

    // 统一事件输出槽位：屏蔽在线 SSE 推送与离线评测采集的差异，避免业务代码重复
    private interface TurnEventSink {
        void onStage(String text);

        void onToken(String chunk);

        void onTrace(TurnTraceSnapshot snapshot);

        void onSilent(SessionStatus status, String message);

        void onDone(String sessionId);

        void onError(String message);
    }

    /**
     * 面向前端的 SSE 流式对话入口（使用 JDK 21 虚拟线程异步驱动）
     */
    public SseEmitter streamChat(ChatRequest request) {
        SseEmitter emitter = new SseEmitter(180_000L);

        TurnEventSink sseSink = new TurnEventSink() {
            @Override
            public void onStage(String text) {
                sendEvent(emitter, "stage", Map.of("text", text));
            }

            @Override
            public void onToken(String chunk) {
                sendEvent(emitter, "token", Map.of("text", chunk));
            }

            @Override
            public void onTrace(TurnTraceSnapshot snapshot) {
                sendEvent(emitter, "trace", snapshot);
            }

            @Override
            public void onSilent(SessionStatus status, String message) {
                sendEvent(emitter, "silent", Map.of(
                        "sessionStatus", status.name(),
                        "message", message
                ));
            }

            @Override
            public void onDone(String sessionId) {
                sendEvent(emitter, "done", Map.of("sessionId", sessionId));
                emitter.complete();
            }

            @Override
            public void onError(String message) {
                sendEvent(emitter, "error", Map.of("message", message));
                emitter.complete();
            }
        };

        Thread.ofVirtual().start(() -> {
            long startMs = System.currentTimeMillis();
            try {
                handleTurn(request, sseSink, startMs);
            } catch (Exception ex) {
                log.error("Chat orchestration failed", ex);
                sseSink.onError("服务处理异常: " + ex.getMessage());
            }
        });

        return emitter;
    }

    /**
     * 面向评测中心的同步执行入口，精确采集首字延迟（TTFT）并汇总本轮轨迹
     */
    public TurnExecutionResult executeTurnForEval(ChatRequest request) {
        long startMs = System.currentTimeMillis();
        StringBuilder replyBuffer = new StringBuilder();
        AtomicReference<String> sessionIdRef = new AtomicReference<>(request.sessionId());
        AtomicReference<TurnTraceSnapshot> traceRef = new AtomicReference<>();
        AtomicBoolean silentRef = new AtomicBoolean(false);
        AtomicLong ttftRef = new AtomicLong(-1L);
        AtomicReference<String> errorRef = new AtomicReference<>();

        TurnEventSink evalSink = new TurnEventSink() {
            @Override
            public void onStage(String text) {
                // No-op during headless evaluation
            }

            @Override
            public void onToken(String chunk) {
                if (ttftRef.get() < 0) {
                    ttftRef.set(System.currentTimeMillis() - startMs);
                }
                replyBuffer.append(chunk);
            }

            @Override
            public void onTrace(TurnTraceSnapshot snapshot) {
                traceRef.set(snapshot);
                sessionIdRef.set(snapshot.sessionId());
            }

            @Override
            public void onSilent(SessionStatus status, String message) {
                silentRef.set(true);
            }

            @Override
            public void onDone(String sessionId) {
                sessionIdRef.set(sessionId);
            }

            @Override
            public void onError(String message) {
                errorRef.set(message);
            }
        };

        try {
            handleTurn(request, evalSink, startMs);
        } catch (Exception ex) {
            log.error("Eval turn execution failed", ex);
            errorRef.set("执行异常: " + ex.getMessage());
        }

        long totalMs = System.currentTimeMillis() - startMs;
        long ttftMs = ttftRef.get() >= 0 ? ttftRef.get() : totalMs;

        return new TurnExecutionResult(
                sessionIdRef.get(),
                replyBuffer.toString().trim(),
                traceRef.get(),
                silentRef.get(),
                ttftMs,
                totalMs,
                errorRef.get()
        );
    }

    private void handleTurn(ChatRequest request, TurnEventSink sink, long startMs) {
        CustomerAccount account = accountRepository.findById(request.userId())
                .orElseThrow(() -> new IllegalArgumentException("测试账号不存在: " + request.userId()));

        ChatSession session = resolveActiveSession(request.sessionId(), account.getUserId());
        String userText = request.message().trim();

        // 先把用户消息持久化到数据库与 Redis 记忆，确保人工坐席或历史记录立即可见
        persistMessage(session.getSessionId(), SenderRole.USER, userText);
        sessionMemoryService.appendMessage(session.getSessionId(), SenderRole.USER, userText);

        TurnTraceContext trace = new TurnTraceContext(sink::onStage);

        // 1. AI 静默锁定规则（S06）：处于排队或人工接管状态时物理跳过大模型调用，AI 绝不插话
        if (session.getStatus() == SessionStatus.QUEUED_FOR_HUMAN
                || session.getStatus() == SessionStatus.HUMAN_HANDLING) {
            trace.setIntent("人工接管中（AI 静默锁）");
            trace.addStep("AI 静默锁定校验", "silenceGuard", RiskDecision.BLOCKED,
                    "当前会话处于【" + session.getStatus().getLabel() + "】状态，AI 坐席严禁插话，消息已同步至人工坐席对话框");

            HandoffSummary existingSummary = readExistingSummary(session.getHandoffSummaryJson());
            long latency = System.currentTimeMillis() - startMs;
            TurnTraceSnapshot snapshot = buildAndPersistTrace(session, trace, existingSummary, latency, false);

            sink.onTrace(snapshot);
            sink.onSilent(session.getStatus(), "会话正由人工坐席接管，消息已实时同步给人工客服（AI 保持静默）");
            sink.onDone(session.getSessionId());
            return;
        }

        // 2. 显式转人工诉求或连续两轮强烈负面情绪的前置拦截检查
        boolean explicitHandoff = sentimentAndRuleGuard.isExplicitHandoffRequest(userText);
        boolean negativeEmotion = sentimentAndRuleGuard.isStrongNegativeEmotion(userText);
        if (negativeEmotion) {
            session.setNegativeTurns(session.getNegativeTurns() + 1);
        } else {
            session.setNegativeTurns(0);
        }

        if (explicitHandoff || session.getNegativeTurns() >= 2) {
            String triggerReason = explicitHandoff
                    ? "消费者显式要求转人工 / 投诉"
                    : "情绪预警：消费者连续两轮表达强烈不满";
            trace.setIntent(explicitHandoff ? "显式转人工诉求" : "负面情绪预警升级");
            trace.addStep("人机协同前置拦截", "sentimentAndRuleGuard", RiskDecision.ESCALATED, triggerReason);
            trace.markEscalationRequired(triggerReason, null);

            String reply = explicitHandoff
                    ? "好的，已为您第一时间转接人工客服专员！您的历史对话与诉求摘要已同步推送至坐席工作台，请稍候片刻。"
                    : "非常理解您当前的心情，给您带来不好的体验我们深表歉意。我已立即为您升级转接高级人工客服专员，专员接手后将优先为您妥善解决！";

            trace.emitStage("正在整理前序对话并生成人工交接摘要…");
            HandoffSummary summary = escalateSession(session, account, trace, triggerReason);

            persistMessage(session.getSessionId(), SenderRole.AI, reply);
            sessionMemoryService.appendMessage(session.getSessionId(), SenderRole.AI, reply);

            long latency = System.currentTimeMillis() - startMs;
            TurnTraceSnapshot snapshot = buildAndPersistTrace(session, trace, summary, latency, true);

            sink.onToken(reply);
            sink.onTrace(snapshot);
            sink.onDone(session.getSessionId());
            return;
        }

        // 3. 发起模型推理前检查 API Key 是否有效
        if (apiKey == null || apiKey.isBlank() || "your-api-key-here".equals(apiKey)) {
            sink.onError("未检测到有效的 AI_API_KEY。请在项目根目录配置 .env（参考 .env.example）并重启后端服务。");
            return;
        }

        // 4. 正常 AI 接待回合：基于 Spring AI ChatClient 流式输出并注入不可篡改的 ToolContext
        trace.emitStage("正在理解您的诉求…");
        List<Message> historyMessages = buildHistoryMessages(session.getSessionId());
        StringBuilder fullReply = new StringBuilder();

        chatClient.prompt()
                .system(AgentPromptTemplates.systemPrompt(account.getDisplayName()))
                .messages(historyMessages)
                .user(userText)
                .tools(customerServiceTools)
                .toolContext(Map.of(
                        "userId", account.getUserId(),
                        "sessionId", session.getSessionId(),
                        "trace", trace
                ))
                .stream()
                .content()
                .doOnNext(chunk -> {
                    if (chunk != null && !chunk.isEmpty()) {
                        fullReply.append(chunk);
                        sink.onToken(chunk);
                    }
                })
                .blockLast();

        String replyText = fullReply.toString().trim();
        if (replyText.isEmpty()) {
            replyText = "抱歉，我暂时未能完整理解您的意思，您可以提供订单号或具体售后需求，我立刻为您核实。";
            sink.onToken(replyText);
        }

        // 5. 对话结束后的升级判定（命中 >50元/退货风控挂起，或连续两轮兜底失败）
        HandoffSummary summary = readExistingSummary(session.getHandoffSummaryJson());
        if (trace.isEscalationTriggered()) {
            session.setFallbackTurns(0);
            trace.emitStage("正在生成结构化人工交接摘要卡片…");
            summary = escalateSession(session, account, trace, trace.getEscalationReason());
        } else if (isCapabilityFallbackTurn(trace, replyText)) {
            session.setFallbackTurns(session.getFallbackTurns() + 1);
            if (session.getFallbackTurns() >= 2) {
                String fallbackReason = "能力兜底：连续两轮未能明确识别或自助办理受阻，自动升级人工";
                trace.addStep("能力兜底升级判定", "fallbackGuard", RiskDecision.ESCALATED, fallbackReason);
                trace.emitStage("正在升级转人工并生成交接摘要…");
                summary = escalateSession(session, account, trace, fallbackReason);
                String appendNotice = "\n\n为避免耽误您的时间，系统已自动为您转接人工客服专员并同步上下文，请稍候片刻。";
                replyText = replyText + appendNotice;
                sink.onToken(appendNotice);
            }
        } else {
            session.setFallbackTurns(0);
        }

        persistMessage(session.getSessionId(), SenderRole.AI, replyText);
        sessionMemoryService.appendMessage(session.getSessionId(), SenderRole.AI, replyText);

        long latency = System.currentTimeMillis() - startMs;
        TurnTraceSnapshot snapshot = buildAndPersistTrace(session, trace, summary, latency, true);

        sink.onTrace(snapshot);
        sink.onDone(session.getSessionId());
    }

    // 触发转人工：生成 6 要素交接摘要并将会话切换为“排队待接入”
    private HandoffSummary escalateSession(
            ChatSession session,
            CustomerAccount account,
            TurnTraceContext trace,
            String triggerReason
    ) {
        List<ChatMessage> allMessages = messageRepository.findBySessionIdOrderByIdAsc(session.getSessionId());
        HandoffSummary summary = handoffSummaryService.generateSummary(account, allMessages, trace, triggerReason);

        session.setStatus(SessionStatus.QUEUED_FOR_HUMAN);
        session.setHandoffSummaryJson(toJson(summary));
        session.setUpdatedAt(LocalDateTime.now());
        sessionRepository.save(session);
        sessionMemoryService.cacheSessionStatus(session.getSessionId(), SessionStatus.QUEUED_FOR_HUMAN);
        return summary;
    }

    // 判断本轮是否属于“未调工具且表达无法处理”的能力兜底回合
    private boolean isCapabilityFallbackTurn(TurnTraceContext trace, String replyText) {
        if (trace.isToolInvoked()) {
            return false;
        }
        return replyText.contains("无法") || replyText.contains("未明白") || replyText.contains("不清楚")
                || replyText.contains("转人工");
    }

    private List<Message> buildHistoryMessages(String sessionId) {
        List<SessionMemoryService.MemoryTurn> recent = sessionMemoryService.getRecentMessages(sessionId);
        // 排除刚刚写入的当前这一句用户消息，避免在 Prompt 中重复传两次
        int limit = Math.max(0, recent.size() - 1);
        List<Message> messages = new ArrayList<>(limit);
        for (int i = 0; i < limit; i++) {
            SessionMemoryService.MemoryTurn turn = recent.get(i);
            if ("USER".equals(turn.role())) {
                messages.add(new UserMessage(turn.content()));
            } else {
                messages.add(new AssistantMessage(turn.content()));
            }
        }
        return messages;
    }

    // 解析当前活跃会话，若原会话已结束则自动新建一轮 AI 接待会话
    private ChatSession resolveActiveSession(String sessionId, String userId) {
        if (sessionId != null && !sessionId.isBlank()) {
            ChatSession existing = sessionRepository.findById(sessionId).orElse(null);
            if (existing != null && existing.getStatus() != SessionStatus.CLOSED) {
                return existing;
            }
        }
        return sessionRepository.findFirstByUserIdOrderByUpdatedAtDesc(userId)
                .filter(s -> s.getStatus() != SessionStatus.CLOSED)
                .orElseGet(() -> {
                    LocalDateTime now = LocalDateTime.now();
                    String newId = "SES-" + userId.toUpperCase() + "-" + System.currentTimeMillis();
                    ChatSession created = ChatSession.builder()
                            .sessionId(newId)
                            .userId(userId)
                            .status(SessionStatus.AI_HANDLING)
                            .negativeTurns(0)
                            .fallbackTurns(0)
                            .totalAiTurns(0)
                            .totalLatencyMs(0L)
                            .createdAt(now)
                            .updatedAt(now)
                            .build();
                    sessionMemoryService.cacheSessionStatus(newId, SessionStatus.AI_HANDLING);
                    return sessionRepository.save(created);
                });
    }

    private void persistMessage(String sessionId, SenderRole role, String content) {
        messageRepository.save(ChatMessage.builder()
                .sessionId(sessionId)
                .senderRole(role)
                .content(content)
                .createdAt(LocalDateTime.now())
                .build());
    }

    // 汇总本轮决策轨迹与服务效率指标并持久化快照
    private TurnTraceSnapshot buildAndPersistTrace(
            ChatSession session,
            TurnTraceContext trace,
            HandoffSummary summary,
            long latencyMs,
            boolean countAsAiTurn
    ) {
        if (countAsAiTurn) {
            session.setTotalAiTurns(session.getTotalAiTurns() + 1);
            session.setTotalLatencyMs(session.getTotalLatencyMs() + latencyMs);
        }

        long avgLatency = session.getTotalAiTurns() == 0
                ? 0L
                : session.getTotalLatencyMs() / session.getTotalAiTurns();

        ServiceMetrics metrics = new ServiceMetrics(
                session.getTotalAiTurns(),
                avgLatency,
                ticketRepository.countByStatus(TicketStatus.AUTO_APPROVED),
                ticketRepository.countByStatus(TicketStatus.PENDING_REVIEW),
                sessionMemoryService.getBlockedRiskCount()
        );

        TurnTraceSnapshot snapshot = new TurnTraceSnapshot(
                session.getSessionId(),
                session.getStatus(),
                trace.getIntent(),
                trace.getExtractedSlots(),
                trace.getSteps(),
                summary,
                latencyMs,
                metrics
        );

        session.setLastTraceJson(toJson(snapshot));
        session.setUpdatedAt(LocalDateTime.now());
        sessionRepository.save(session);
        return snapshot;
    }

    private HandoffSummary readExistingSummary(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, HandoffSummary.class);
        } catch (Exception ex) {
            return null;
        }
    }

    private String toJson(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (Exception ex) {
            return null;
        }
    }

    // 向 SSE 客户端单次序列化发送事件（对 emitter 加锁防止虚拟线程并发写冲突，用 TEXT_PLAIN 避免二次 JSON 转义）
    private void sendEvent(SseEmitter emitter, String eventName, Object payload) {
        try {
            String json = objectMapper.writeValueAsString(payload);
            synchronized (emitter) {
                emitter.send(SseEmitter.event()
                        .name(eventName)
                        .data(json, MediaType.TEXT_PLAIN));
            }
        } catch (IOException ex) {
            log.debug("SSE client disconnected while sending {}: {}", eventName, ex.getMessage());
        }
    }
}
