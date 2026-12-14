package com.agent.service.service;

import com.agent.service.domain.entity.ChatMessage;
import com.agent.service.domain.entity.ChatSession;
import com.agent.service.domain.entity.CustomerAccount;
import com.agent.service.domain.entity.CustomerOrder;
import com.agent.service.domain.enums.OrderStatus;
import com.agent.service.domain.enums.SenderRole;
import com.agent.service.domain.enums.SessionStatus;
import com.agent.service.repository.ChatMessageRepository;
import com.agent.service.repository.ChatSessionRepository;
import com.agent.service.repository.CustomerAccountRepository;
import com.agent.service.repository.CustomerOrderRepository;
import com.agent.service.repository.RefundTicketRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 演示沙箱数据初始化与一键重置服务
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SandboxService {

    private final CustomerAccountRepository accountRepository;
    private final CustomerOrderRepository orderRepository;
    private final RefundTicketRepository ticketRepository;
    private final ChatSessionRepository sessionRepository;
    private final ChatMessageRepository messageRepository;
    private final SessionMemoryService sessionMemoryService;
    private final ObjectMapper objectMapper;

    /**
     * 应用启动时若账号表为空，则自动写入默认沙箱数据
     */
    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void initIfEmpty() {
        if (accountRepository.count() == 0) {
            seedSandboxData();
            log.info("Initialized default sandbox demo data.");
        }
    }

    /**
     * 清空业务表与 Redis 缓存后重新灌入初始测试数据（演示重置与评测用例隔离均调用此方法）
     */
    @Transactional
    public void resetSandbox() {
        messageRepository.deleteAllInBatch();
        ticketRepository.deleteAllInBatch();
        sessionRepository.deleteAllInBatch();
        orderRepository.deleteAllInBatch();
        accountRepository.deleteAllInBatch();
        sessionMemoryService.clearAllSandboxKeys();
        seedSandboxData();
        log.info("Sandbox demo data reset to initial state.");
    }

    // 写入预置的 2 个消费者账号、3 笔测试订单及双方初始会话
    private void seedSandboxData() {
        LocalDateTime now = LocalDateTime.now();

        CustomerAccount userA = CustomerAccount.builder()
                .userId("user_a")
                .username("test_user_a")
                .displayName("测试用户 A")
                .phone("138****1001")
                .build();
        CustomerAccount userB = CustomerAccount.builder()
                .userId("user_b")
                .username("test_user_b")
                .displayName("测试用户 B")
                .phone("139****2002")
                .build();
        accountRepository.saveAll(List.of(userA, userB));

        CustomerOrder order1 = CustomerOrder.builder()
                .orderNo("ORD20261208001")
                .userId("user_a")
                .productName("便携数据线")
                .paidAmount(new BigDecimal("29.00"))
                .orderStatus(OrderStatus.SIGNED)
                .logisticsCompany("顺丰速运")
                .trackingNo("SF1029384756")
                .logisticsLatest("已签收，签收人：本人（门卫代收点）")
                .logisticsTimelineJson(toJson(List.of(
                        Map.of("time", "2026-12-09 14:20", "desc", "已签收，签收人：本人（门卫代收点）"),
                        Map.of("time", "2026-12-09 08:45", "desc", "快递员正在派送中（联系电话：13800001234）"),
                        Map.of("time", "2026-12-08 19:10", "desc", "商家已发货，顺丰速运已揽收")
                )))
                .deliveredAt(now.minusDays(1))
                .createdAt(now.minusDays(2))
                .build();

        CustomerOrder order2 = CustomerOrder.builder()
                .orderNo("ORD20261207002")
                .userId("user_a")
                .productName("降噪蓝牙耳机")
                .paidAmount(new BigDecimal("299.00"))
                .orderStatus(OrderStatus.SIGNED)
                .logisticsCompany("京东物流")
                .trackingNo("JD9988776655")
                .logisticsLatest("已签收，感谢使用京东物流")
                .logisticsTimelineJson(toJson(List.of(
                        Map.of("time", "2026-12-08 16:05", "desc", "已签收，感谢使用京东物流"),
                        Map.of("time", "2026-12-08 09:30", "desc", "京东快递员派送中"),
                        Map.of("time", "2026-12-07 20:00", "desc", "京东仓出库完成，已发往目的地分拣中心")
                )))
                .deliveredAt(now.minusDays(2))
                .createdAt(now.minusDays(3))
                .build();

        CustomerOrder order3 = CustomerOrder.builder()
                .orderNo("ORD20261209003")
                .userId("user_b")
                .productName("机械键盘")
                .paidAmount(new BigDecimal("499.00"))
                .orderStatus(OrderStatus.IN_TRANSIT)
                .logisticsCompany("中通快递")
                .trackingNo("ZT5566778899")
                .logisticsLatest("快件已到达【上海浦东转运中心】，正发往下一站")
                .logisticsTimelineJson(toJson(List.of(
                        Map.of("time", "2026-12-10 06:15", "desc", "快件已到达【上海浦东转运中心】，正发往下一站"),
                        Map.of("time", "2026-12-09 21:40", "desc", "杭州萧山分拣中心已发出"),
                        Map.of("time", "2026-12-09 17:30", "desc", "商家已发货，中通快递已揽收")
                )))
                .deliveredAt(null)
                .createdAt(now.minusDays(1))
                .build();

        orderRepository.saveAll(List.of(order1, order2, order3));

        createInitialSession("SES-USER-A", "user_a", "测试用户 A", now);
        createInitialSession("SES-USER-B", "user_b", "测试用户 B", now);
    }

    private void createInitialSession(String sessionId, String userId, String displayName, LocalDateTime now) {
        ChatSession session = ChatSession.builder()
                .sessionId(sessionId)
                .userId(userId)
                .status(SessionStatus.AI_HANDLING)
                .negativeTurns(0)
                .fallbackTurns(0)
                .totalAiTurns(0)
                .totalLatencyMs(0L)
                .createdAt(now)
                .updatedAt(now)
                .build();
        sessionRepository.save(session);
        sessionMemoryService.cacheSessionStatus(sessionId, SessionStatus.AI_HANDLING);

        ChatMessage welcome = ChatMessage.builder()
                .sessionId(sessionId)
                .senderRole(SenderRole.AI)
                .content("您好，" + displayName + "！我是智能售后客服助手，可为您解答退换货政策、实时查询名下订单与物流进度，并协助办理常规售后退款。请问有什么可以帮您？")
                .createdAt(now)
                .build();
        messageRepository.save(welcome);
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ex) {
            return "[]";
        }
    }
}
