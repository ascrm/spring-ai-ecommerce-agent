package com.agent.service.service;

import com.agent.service.domain.entity.ChatMessage;
import com.agent.service.domain.entity.ChatSession;
import com.agent.service.domain.entity.CustomerOrder;
import com.agent.service.domain.entity.RefundTicket;
import com.agent.service.domain.enums.OrderStatus;
import com.agent.service.domain.enums.SenderRole;
import com.agent.service.domain.enums.SessionStatus;
import com.agent.service.domain.enums.TicketStatus;
import com.agent.service.repository.ChatMessageRepository;
import com.agent.service.repository.ChatSessionRepository;
import com.agent.service.repository.CustomerOrderRepository;
import com.agent.service.repository.RefundTicketRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * 人工坐席协同与工单审批服务（负责四态流转与审核结果回推）
 */
@Service
@RequiredArgsConstructor
public class HumanWorkspaceService {

    private final ChatSessionRepository sessionRepository;
    private final ChatMessageRepository messageRepository;
    private final RefundTicketRepository ticketRepository;
    private final CustomerOrderRepository orderRepository;
    private final SessionMemoryService sessionMemoryService;

    /**
     * 人工坐席接入会话：切换状态为“人工接管中”并锁定 AI 静默
     */
    @Transactional
    public ChatSession takeoverSession(String sessionId) {
        ChatSession session = getSessionOrThrow(sessionId);
        if (session.getStatus() == SessionStatus.CLOSED) {
            throw new IllegalStateException("该会话已结束，无法接入");
        }
        session.setStatus(SessionStatus.HUMAN_HANDLING);
        session.setUpdatedAt(LocalDateTime.now());
        sessionRepository.save(session);
        sessionMemoryService.cacheSessionStatus(sessionId, SessionStatus.HUMAN_HANDLING);

        saveSystemMessage(sessionId, "人工客服坐席已接入会话，AI 坐席已进入静默锁定状态。");
        return session;
    }

    /**
     * 人工坐席发送回复消息并同步写入对话记忆
     */
    @Transactional
    public ChatMessage sendHumanReply(String sessionId, String content) {
        ChatSession session = getSessionOrThrow(sessionId);
        if (session.getStatus() != SessionStatus.HUMAN_HANDLING) {
            throw new IllegalStateException("请先点击“接入会话”后再发送人工客服回复");
        }
        ChatMessage msg = ChatMessage.builder()
                .sessionId(sessionId)
                .senderRole(SenderRole.HUMAN_AGENT)
                .content(content.trim())
                .createdAt(LocalDateTime.now())
                .build();
        ChatMessage saved = messageRepository.save(msg);
        sessionMemoryService.appendMessage(sessionId, SenderRole.HUMAN_AGENT, saved.getContent());
        return saved;
    }

    /**
     * 结束人工服务，将会话释放回“AI 接待中”状态并清零负面/兜底计数
     */
    @Transactional
    public ChatSession releaseSession(String sessionId) {
        ChatSession session = getSessionOrThrow(sessionId);
        session.setStatus(SessionStatus.AI_HANDLING);
        session.setNegativeTurns(0);
        session.setFallbackTurns(0);
        session.setUpdatedAt(LocalDateTime.now());
        sessionRepository.save(session);
        sessionMemoryService.cacheSessionStatus(sessionId, SessionStatus.AI_HANDLING);

        saveSystemMessage(sessionId, "人工客服已结束人工接待，会话已释放回 AI 接待中状态。");
        return session;
    }

    /**
     * 结束当前会话，将状态置为 CLOSED
     */
    @Transactional
    public ChatSession closeSession(String sessionId) {
        ChatSession session = getSessionOrThrow(sessionId);
        session.setStatus(SessionStatus.CLOSED);
        session.setUpdatedAt(LocalDateTime.now());
        sessionRepository.save(session);
        sessionMemoryService.cacheSessionStatus(sessionId, SessionStatus.CLOSED);

        saveSystemMessage(sessionId, "本次服务已结束，感谢您的咨询。");
        return session;
    }

    /**
     * 人工审批通过待审核工单：更新工单与订单为已退款，并向会话推送审批结果通知
     */
    @Transactional
    public RefundTicket approveTicket(String ticketNo, String remark) {
        RefundTicket ticket = ticketRepository.findById(ticketNo)
                .orElseThrow(() -> new IllegalArgumentException("未找到售后工单: " + ticketNo));
        if (ticket.getStatus() != TicketStatus.PENDING_REVIEW) {
            throw new IllegalStateException("仅“待人工审核”状态的工单可执行审批操作");
        }

        ticket.setStatus(TicketStatus.APPROVED);
        ticket.setReviewRemark(remark != null && !remark.isBlank() ? remark.trim() : "人工专员审核通过");
        ticket.setUpdatedAt(LocalDateTime.now());
        ticketRepository.save(ticket);

        orderRepository.findById(ticket.getOrderNo()).ifPresent(order -> {
            order.setOrderStatus(OrderStatus.REFUNDED);
            orderRepository.save(order);
        });

        String notice = String.format(
                "【售后工单审批通过】工单 %s（订单 %s，金额 ¥%s）已由人工专员审核通过，退款将原路退回您的支付账户。",
                ticket.getTicketNo(), ticket.getOrderNo(), ticket.getAmount()
        );
        saveNotification(ticket.getSessionId(), SenderRole.HUMAN_AGENT, notice);
        return ticket;
    }

    /**
     * 人工驳回待审核工单：校验驳回原因必填并向会话推送驳回通知
     */
    @Transactional
    public RefundTicket rejectTicket(String ticketNo, String remark) {
        if (remark == null || remark.isBlank()) {
            throw new IllegalArgumentException("驳回售后申请必须填写驳回原因");
        }
        RefundTicket ticket = ticketRepository.findById(ticketNo)
                .orElseThrow(() -> new IllegalArgumentException("未找到售后工单: " + ticketNo));
        if (ticket.getStatus() != TicketStatus.PENDING_REVIEW) {
            throw new IllegalStateException("仅“待人工审核”状态的工单可执行驳回操作");
        }

        ticket.setStatus(TicketStatus.REJECTED);
        ticket.setReviewRemark(remark.trim());
        ticket.setUpdatedAt(LocalDateTime.now());
        ticketRepository.save(ticket);

        String notice = String.format(
                "【售后工单驳回通知】您提交的工单 %s（订单 %s）未通过审核，原因：%s。如有疑问请直接回复联系人工专员。",
                ticket.getTicketNo(), ticket.getOrderNo(), remark.trim()
        );
        saveNotification(ticket.getSessionId(), SenderRole.HUMAN_AGENT, notice);
        return ticket;
    }

    private ChatSession getSessionOrThrow(String sessionId) {
        return sessionRepository.findById(sessionId)
                .orElseThrow(() -> new IllegalArgumentException("会话不存在: " + sessionId));
    }

    private void saveSystemMessage(String sessionId, String text) {
        saveNotification(sessionId, SenderRole.SYSTEM, text);
    }

    private void saveNotification(String sessionId, SenderRole role, String text) {
        ChatMessage msg = ChatMessage.builder()
                .sessionId(sessionId)
                .senderRole(role)
                .content(text)
                .createdAt(LocalDateTime.now())
                .build();
        messageRepository.save(msg);
        if (role == SenderRole.HUMAN_AGENT) {
            sessionMemoryService.appendMessage(sessionId, role, text);
        }
    }
}
