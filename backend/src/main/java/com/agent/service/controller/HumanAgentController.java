package com.agent.service.controller;

import com.agent.service.common.ApiResponse;
import com.agent.service.domain.dto.HumanReplyRequest;
import com.agent.service.domain.dto.TicketReviewRequest;
import com.agent.service.domain.entity.ChatMessage;
import com.agent.service.domain.entity.ChatSession;
import com.agent.service.domain.entity.RefundTicket;
import com.agent.service.service.HumanWorkspaceService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 人工坐席协同操作与售后工单审批控制器
 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class HumanAgentController {

    private final HumanWorkspaceService humanWorkspaceService;

    /**
     * 人工坐席接入会话（状态流转为 HUMAN_HANDLING，AI 进入静默锁定）
     */
    @PostMapping("/sessions/{sessionId}/takeover")
    public ApiResponse<ChatSession> takeoverSession(@PathVariable String sessionId) {
        return ApiResponse.ok("人工坐席已接入", humanWorkspaceService.takeoverSession(sessionId));
    }

    /**
     * 以人工客服身份向消费者发送回复消息
     */
    @PostMapping("/sessions/{sessionId}/human-reply")
    public ApiResponse<ChatMessage> sendHumanReply(
            @PathVariable String sessionId,
            @Valid @RequestBody HumanReplyRequest request
    ) {
        return ApiResponse.ok(humanWorkspaceService.sendHumanReply(sessionId, request.content()));
    }

    /**
     * 结束人工接待，将会话释放回 AI 智能客服接待状态
     */
    @PostMapping("/sessions/{sessionId}/release")
    public ApiResponse<ChatSession> releaseSession(@PathVariable String sessionId) {
        return ApiResponse.ok("已释放回 AI 接待", humanWorkspaceService.releaseSession(sessionId));
    }

    /**
     * 彻底结束当前客服会话
     */
    @PostMapping("/sessions/{sessionId}/close")
    public ApiResponse<ChatSession> closeSession(@PathVariable String sessionId) {
        return ApiResponse.ok("会话已结束", humanWorkspaceService.closeSession(sessionId));
    }

    /**
     * 人工审批通过待审核售后工单，同步将订单更新为已全额退款并通知消费者
     */
    @PostMapping("/tickets/{ticketNo}/approve")
    public ApiResponse<RefundTicket> approveTicket(
            @PathVariable String ticketNo,
            @RequestBody(required = false) TicketReviewRequest request
    ) {
        String remark = request == null ? null : request.remark();
        return ApiResponse.ok("工单已审批通过", humanWorkspaceService.approveTicket(ticketNo, remark));
    }

    /**
     * 人工驳回待审核售后工单（必须填写驳回原因）并通知消费者
     */
    @PostMapping("/tickets/{ticketNo}/reject")
    public ApiResponse<RefundTicket> rejectTicket(
            @PathVariable String ticketNo,
            @RequestBody TicketReviewRequest request
    ) {
        String remark = request == null ? null : request.remark();
        return ApiResponse.ok("工单已驳回", humanWorkspaceService.rejectTicket(ticketNo, remark));
    }
}
