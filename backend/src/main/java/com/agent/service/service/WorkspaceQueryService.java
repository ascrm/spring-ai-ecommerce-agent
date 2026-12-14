package com.agent.service.service;

import com.agent.service.domain.dto.ServiceMetrics;
import com.agent.service.domain.dto.TurnTraceSnapshot;
import com.agent.service.domain.dto.WorkspaceBootstrapResponse;
import com.agent.service.domain.entity.ChatMessage;
import com.agent.service.domain.entity.ChatSession;
import com.agent.service.domain.entity.CustomerAccount;
import com.agent.service.domain.enums.SessionStatus;
import com.agent.service.domain.enums.TicketStatus;
import com.agent.service.repository.ChatMessageRepository;
import com.agent.service.repository.ChatSessionRepository;
import com.agent.service.repository.CustomerAccountRepository;
import com.agent.service.repository.CustomerOrderRepository;
import com.agent.service.repository.RefundTicketRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * 工作台聚合查询服务（一次性返回登录用户、会话、消息、透视追踪、订单与工单台账）
 */
@Service
@RequiredArgsConstructor
public class WorkspaceQueryService {

    private final CustomerAccountRepository accountRepository;
    private final ChatSessionRepository sessionRepository;
    private final ChatMessageRepository messageRepository;
    private final CustomerOrderRepository orderRepository;
    private final RefundTicketRepository ticketRepository;
    private final SessionMemoryService sessionMemoryService;
    private final ObjectMapper objectMapper;

    /**
     * 获取工作台首屏启动或刷新所需的全量状态数据
     */
    public WorkspaceBootstrapResponse getBootstrap(String userId) {
        List<CustomerAccount> users = accountRepository.findAllByOrderByUserIdAsc();
        CustomerAccount currentUser = accountRepository.findById(userId)
                .orElseGet(() -> users.isEmpty() ? null : users.getFirst());

        if (currentUser == null) {
            return new WorkspaceBootstrapResponse(
                    null, List.of(), null, List.of(), null, List.of(), List.of()
            );
        }

        ChatSession session = sessionRepository.findFirstByUserIdOrderByUpdatedAtDesc(currentUser.getUserId())
                .orElseGet(() -> {
                    LocalDateTime now = LocalDateTime.now();
                    ChatSession created = ChatSession.builder()
                            .sessionId("SES-" + currentUser.getUserId().toUpperCase())
                            .userId(currentUser.getUserId())
                            .status(SessionStatus.AI_HANDLING)
                            .negativeTurns(0)
                            .fallbackTurns(0)
                            .totalAiTurns(0)
                            .totalLatencyMs(0L)
                            .createdAt(now)
                            .updatedAt(now)
                            .build();
                    return sessionRepository.save(created);
                });

        List<ChatMessage> messages = messageRepository.findBySessionIdOrderByIdAsc(session.getSessionId());
        TurnTraceSnapshot traceSnapshot = parseTrace(session);

        return new WorkspaceBootstrapResponse(
                currentUser,
                users,
                session,
                messages,
                traceSnapshot,
                orderRepository.findAllByOrderByCreatedAtDesc(),
                ticketRepository.findAllByOrderByCreatedAtDesc()
        );
    }

    private TurnTraceSnapshot parseTrace(ChatSession session) {
        if (session.getLastTraceJson() != null && !session.getLastTraceJson().isBlank()) {
            try {
                TurnTraceSnapshot cached = objectMapper.readValue(session.getLastTraceJson(), TurnTraceSnapshot.class);
                // 用实时会话状态和实时指标覆盖缓存快照，确保人工接管或审批工单后右侧面板立即刷新
                return new TurnTraceSnapshot(
                        cached.sessionId(),
                        session.getStatus(),
                        cached.intent(),
                        cached.extractedSlots(),
                        cached.steps(),
                        cached.handoffSummary(),
                        cached.latencyMs(),
                        buildLiveMetrics(session)
                );
            } catch (Exception ignored) {
            }
        }
        return new TurnTraceSnapshot(
                session.getSessionId(),
                session.getStatus(),
                "待机就绪",
                Map.of(),
                Collections.emptyList(),
                null,
                0L,
                buildLiveMetrics(session)
        );
    }

    private ServiceMetrics buildLiveMetrics(ChatSession session) {
        long avgLatency = session.getTotalAiTurns() == 0
                ? 0L
                : session.getTotalLatencyMs() / session.getTotalAiTurns();
        return new ServiceMetrics(
                session.getTotalAiTurns(),
                avgLatency,
                ticketRepository.countByStatus(TicketStatus.AUTO_APPROVED),
                ticketRepository.countByStatus(TicketStatus.PENDING_REVIEW),
                sessionMemoryService.getBlockedRiskCount()
        );
    }
}
