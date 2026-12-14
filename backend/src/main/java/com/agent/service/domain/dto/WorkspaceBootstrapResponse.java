package com.agent.service.domain.dto;

import com.agent.service.domain.entity.ChatMessage;
import com.agent.service.domain.entity.ChatSession;
import com.agent.service.domain.entity.CustomerAccount;
import com.agent.service.domain.entity.CustomerOrder;
import com.agent.service.domain.entity.RefundTicket;

import java.util.List;

/**
 * 工作台首屏初始化聚合返回 DTO
 */
public record WorkspaceBootstrapResponse(
        CustomerAccount currentUser,
        List<CustomerAccount> users,
        ChatSession session,
        List<ChatMessage> messages,
        TurnTraceSnapshot latestTrace,
        List<CustomerOrder> orders,
        List<RefundTicket> tickets
) {
}
