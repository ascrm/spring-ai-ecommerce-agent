package com.agent.service.domain.entity;

import com.agent.service.domain.enums.RefundType;
import com.agent.service.domain.enums.TicketStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 售后退款工单实体
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "refund_ticket")
public class RefundTicket {

    /**
     * 售后工单号
     */
    @Id
    @Column(name = "ticket_no", length = 64)
    private String ticketNo;

    /**
     * 关联订单编号
     */
    @Column(name = "order_no", nullable = false, length = 64)
    private String orderNo;

    /**
     * 申请人用户 ID
     */
    @Column(name = "user_id", nullable = false, length = 64)
    private String userId;

    /**
     * 发起售后的会话 ID（用于人工审批后向原会话推送通知）
     */
    @Column(name = "session_id", nullable = false, length = 64)
    private String sessionId;

    /**
     * 售后类型（仅退款 / 退货退款）
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "refund_type", nullable = false, length = 32)
    private RefundType refundType;

    /**
     * 退款金额（元）
     */
    @Column(name = "amount", nullable = false, precision = 10, scale = 2)
    private BigDecimal amount;

    /**
     * 消费者填写的退款原因
     */
    @Column(name = "reason", nullable = false, length = 255)
    private String reason;

    /**
     * 工单审批状态
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private TicketStatus status;

    /**
     * 命中的风控规则说明
     */
    @Column(name = "risk_rule_hit", nullable = false, length = 255)
    private String riskRuleHit;

    /**
     * 人工坐席审批或驳回备注
     */
    @Column(name = "review_remark", length = 255)
    private String reviewRemark;

    /**
     * 创建时间
     */
    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    /**
     * 最后更新时间
     */
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
