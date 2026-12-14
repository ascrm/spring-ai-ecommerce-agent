package com.agent.service.service;

import com.agent.service.agent.TurnTraceContext;
import com.agent.service.domain.entity.CustomerOrder;
import com.agent.service.domain.entity.RefundTicket;
import com.agent.service.domain.enums.OrderStatus;
import com.agent.service.domain.enums.RefundType;
import com.agent.service.domain.enums.RiskDecision;
import com.agent.service.domain.enums.TicketStatus;
import com.agent.service.repository.CustomerOrderRepository;
import com.agent.service.repository.RefundTicketRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 售后资金风控与确定性规则引擎（核心业务壁垒，优先级高于大模型自由发挥）
 * 依次执行：Redis 并发幂等锁 -> 跨账号归属校验 -> 防重单校验 -> 订单状态/7天维权期校验 -> 50元分级审批
 */
@Service
@RequiredArgsConstructor
public class RefundRiskService {

    private static final DateTimeFormatter TICKET_TIME_FMT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final OrderService orderService;
    private final CustomerOrderRepository orderRepository;
    private final RefundTicketRepository ticketRepository;
    private final SessionMemoryService sessionMemoryService;

    // 自动极速退款金额上限（默认 50.00 元）
    @Value("${app.risk.auto-refund-limit:50.00}")
    private BigDecimal autoRefundLimit;

    // 签收后允许线上自助售后的维权期天数（默认 7 天）
    @Value("${app.risk.after-sales-window-days:7}")
    private int afterSalesWindowDays;

    /**
     * 处理售后退款申请，严格按确定性风控规则决定“自动通过”还是“挂起转人工”
     */
    @Transactional
    public String processAfterSalesRequest(
            String currentUserId,
            String sessionId,
            String rawOrderNo,
            String rawRefundType,
            String rawReason,
            TurnTraceContext trace
    ) {
        String orderNo = rawOrderNo == null ? "" : rawOrderNo.trim().toUpperCase();
        RefundType refundType = parseRefundType(rawRefundType);
        String reason = (rawReason == null || rawReason.isBlank()) ? "消费者发起售后申请" : rawReason.trim();

        trace.setIntent("售后退款办理");
        trace.putSlot("orderNo", orderNo);
        trace.putSlot("refundType", refundType.getLabel());
        trace.putSlot("reason", reason);
        trace.emitStage("正在校验账号归属与资金风控规则…");

        // 获取基于订单号的 Redis 分布式锁，防止短时间内并发重复提交
        if (!sessionMemoryService.tryAcquireRefundLock(orderNo)) {
            trace.addStep("并发幂等锁校验", "submitAfterSalesRefund", RiskDecision.INFO,
                    "订单 " + orderNo + " 正在处理售后请求，拦截并发重复提交");
            return "该订单正在处理售后申请，请勿重复提交，稍后为您同步最新工单状态。";
        }

        try {
            // 1. 账号数据越权隔离规则校验
            Optional<CustomerOrder> orderOpt = orderService.findOrderWithOwnershipCheck(
                    orderNo, currentUserId, "submitAfterSalesRefund", trace
            );
            if (orderOpt.isEmpty()) {
                return OrderService.UNAUTHORIZED_OR_NOT_FOUND_MSG;
            }
            CustomerOrder order = orderOpt.get();

            // 2. 防重复提交规则校验（同一订单已存在未驳回的有效工单时直接反馈进度）
            Optional<RefundTicket> existingOpt = ticketRepository.findFirstByOrderNoAndStatusInOrderByCreatedAtDesc(
                    orderNo,
                    List.of(TicketStatus.PENDING_REVIEW, TicketStatus.AUTO_APPROVED, TicketStatus.APPROVED)
            );
            if (existingOpt.isPresent()) {
                RefundTicket existing = existingOpt.get();
                trace.addStep("防重复提交校验", "submitAfterSalesRefund", RiskDecision.INFO,
                        "订单 " + orderNo + " 已存在有效工单 " + existing.getTicketNo()
                                + "（" + existing.getStatus().getLabel() + "），禁止重复创建");
                return String.format(
                        "订单 %s 已存在处理中的售后工单（工单号：%s，当前状态：%s，申请类型：%s，金额：¥%s），无需重复提交。请耐心等待或告知我您想了解的进度问题。",
                        orderNo, existing.getTicketNo(), existing.getStatus().getLabel(),
                        existing.getRefundType().getLabel(), existing.getAmount()
                );
            }

            // 3. 订单生命周期状态与 7 天售后维权期校验
            if (order.getOrderStatus() == OrderStatus.CANCELLED) {
                sessionMemoryService.incrementBlockedRiskCount();
                trace.addStep("订单业务状态校验", "submitAfterSalesRefund", RiskDecision.BLOCKED,
                        "订单 " + orderNo + " 状态为已取消，拦截售后申请");
                return "订单 " + orderNo + "（" + order.getProductName() + "）已取消，当前状态不支持重复申请退款。";
            }
            if (order.getOrderStatus() == OrderStatus.REFUNDED) {
                sessionMemoryService.incrementBlockedRiskCount();
                trace.addStep("订单业务状态校验", "submitAfterSalesRefund", RiskDecision.BLOCKED,
                        "订单 " + orderNo + " 已完成全额退款，拦截重复申请");
                return "订单 " + orderNo + "（" + order.getProductName() + "）已完成全额退款，资金已按原支付路径退回，无法重复办理。";
            }
            if (order.getOrderStatus() == OrderStatus.SIGNED && order.getDeliveredAt() != null
                    && order.getDeliveredAt().plusDays(afterSalesWindowDays).isBefore(LocalDateTime.now())) {
                sessionMemoryService.incrementBlockedRiskCount();
                trace.addStep("售后维权期校验", "submitAfterSalesRefund", RiskDecision.BLOCKED,
                        "订单 " + orderNo + " 签收已超过 " + afterSalesWindowDays + " 天售后维权期，拦截自助退款");
                return "订单 " + orderNo + "（" + order.getProductName() + "）签收时间已超过 "
                        + afterSalesWindowDays + " 天售后维权期，暂不支持自助申请退款，如需协助可申请转人工核实。";
            }

            // 4. 售后分级审批阈值规则：仅退款且 <=50元 自动通过；>50元 或 退货退款 挂起转人工
            LocalDateTime now = LocalDateTime.now();
            String ticketNo = generateTicketNo();
            boolean isAutoFastTrack = refundType == RefundType.REFUND_ONLY
                    && order.getPaidAmount().compareTo(autoRefundLimit) <= 0;

            if (isAutoFastTrack) {
                String ruleHit = "小额极速通道（仅退款且实付 ≤ " + autoRefundLimit + " 元）";
                RefundTicket ticket = RefundTicket.builder()
                        .ticketNo(ticketNo)
                        .orderNo(orderNo)
                        .userId(currentUserId)
                        .sessionId(sessionId)
                        .refundType(refundType)
                        .amount(order.getPaidAmount())
                        .reason(reason)
                        .status(TicketStatus.AUTO_APPROVED)
                        .riskRuleHit(ruleHit)
                        .createdAt(now)
                        .updatedAt(now)
                        .build();
                ticketRepository.save(ticket);

                order.setOrderStatus(OrderStatus.REFUNDED);
                orderRepository.save(order);

                trace.addStep("资金风控分级审批", "submitAfterSalesRefund", RiskDecision.PASS,
                        "实付 ¥" + order.getPaidAmount() + " ≤ ¥" + autoRefundLimit
                                + " 且类型为仅退款，自动极速审批通过，生成工单 " + ticketNo);

                return String.format(
                        "【极速退款已自动通过】已为您办理订单 %s（%s）的仅退款申请，售后单号：%s，退款金额：¥%s，状态：已自动通过。资金已触发原路退回（微信/支付宝预计 1 小时内到账，银行卡 1-3 个工作日）。",
                        orderNo, order.getProductName(), ticketNo, order.getPaidAmount()
                );
            } else {
                String ruleHit = buildEscalationRuleLabel(order.getPaidAmount(), refundType);
                RefundTicket ticket = RefundTicket.builder()
                        .ticketNo(ticketNo)
                        .orderNo(orderNo)
                        .userId(currentUserId)
                        .sessionId(sessionId)
                        .refundType(refundType)
                        .amount(order.getPaidAmount())
                        .reason(reason)
                        .status(TicketStatus.PENDING_REVIEW)
                        .riskRuleHit(ruleHit)
                        .createdAt(now)
                        .updatedAt(now)
                        .build();
                ticketRepository.save(ticket);

                sessionMemoryService.incrementBlockedRiskCount();
                trace.addStep("资金风控分级审批", "submitAfterSalesRefund", RiskDecision.ESCALATED,
                        ruleHit + "，已拦截自动放款并生成待审核工单 " + ticketNo + "，自动触发转人工流程");
                trace.markEscalationRequired(ruleHit, orderNo);

                return String.format(
                        "【已触发大额/退货风控复核并转接人工】订单 %s（%s，实付 ¥%s，类型：%s）命中风控规则（%s）。系统已为您生成待人工审核工单 %s，并已将您的诉求同步转入人工客服队列，专员接管后将立即为您加急核实处理。",
                        orderNo, order.getProductName(), order.getPaidAmount(),
                        refundType.getLabel(), ruleHit, ticketNo
                );
            }
        } finally {
            sessionMemoryService.releaseRefundLock(orderNo);
        }
    }

    // 将大模型传入的售后类型字符串标准化为枚举
    private RefundType parseRefundType(String raw) {
        if (raw == null) {
            return RefundType.REFUND_ONLY;
        }
        String normalized = raw.trim().toUpperCase();
        if (normalized.contains("RETURN") || raw.contains("退货")) {
            return RefundType.RETURN_REFUND;
        }
        return RefundType.REFUND_ONLY;
    }

    // 根据命中的风控条件生成可读的规则提示文案
    private String buildEscalationRuleLabel(BigDecimal amount, RefundType refundType) {
        boolean overLimit = amount.compareTo(autoRefundLimit) > 0;
        boolean needReturnCheck = refundType == RefundType.RETURN_REFUND;
        if (overLimit && needReturnCheck) {
            return "触发 >" + autoRefundLimit + "元 大额风控且退货退款需人工验货";
        }
        if (overLimit) {
            return "触发 >" + autoRefundLimit + "元 退款风控拦截";
        }
        return "退货退款需人工核验退回商品状态";
    }

    // 生成带时间戳与随机尾号的售后工单号
    private String generateTicketNo() {
        int suffix = ThreadLocalRandom.current().nextInt(100, 999);
        return "RFD" + LocalDateTime.now().format(TICKET_TIME_FMT) + suffix;
    }
}
