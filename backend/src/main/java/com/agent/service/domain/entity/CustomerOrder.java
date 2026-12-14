package com.agent.service.domain.entity;

import com.agent.service.domain.enums.OrderStatus;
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
 * 消费者订单与物流轨迹实体
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "customer_order")
public class CustomerOrder {

    /**
     * 订单编号
     */
    @Id
    @Column(name = "order_no", length = 64)
    private String orderNo;

    /**
     * 订单归属用户 ID（用于跨账号越权隔离校验）
     */
    @Column(name = "user_id", nullable = false, length = 64)
    private String userId;

    /**
     * 商品名称
     */
    @Column(name = "product_name", nullable = false, length = 128)
    private String productName;

    /**
     * 实付金额（元，资金风控阈值校验基准）
     */
    @Column(name = "paid_amount", nullable = false, precision = 10, scale = 2)
    private BigDecimal paidAmount;

    /**
     * 订单生命周期状态
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "order_status", nullable = false, length = 32)
    private OrderStatus orderStatus;

    /**
     * 物流承运商名称
     */
    @Column(name = "logistics_company", nullable = false, length = 64)
    private String logisticsCompany;

    /**
     * 快递运单号
     */
    @Column(name = "tracking_no", nullable = false, length = 64)
    private String trackingNo;

    /**
     * 最新一条物流动态描述
     */
    @Column(name = "logistics_latest", nullable = false, length = 255)
    private String logisticsLatest;

    /**
     * 完整物流轨迹节点 JSON 数组
     */
    @Column(name = "logistics_timeline_json", nullable = false, columnDefinition = "TEXT")
    private String logisticsTimelineJson;

    /**
     * 签收时间（用于校验 7 天售后维权期）
     */
    @Column(name = "delivered_at")
    private LocalDateTime deliveredAt;

    /**
     * 下单时间
     */
    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
}
