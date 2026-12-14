package com.agent.service.service;

import com.agent.service.agent.TurnTraceContext;
import com.agent.service.domain.entity.CustomerOrder;
import com.agent.service.domain.enums.RiskDecision;
import com.agent.service.repository.CustomerOrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

/**
 * 订单查询与跨账号越权隔离校验服务
 */
@Service
@RequiredArgsConstructor
public class OrderService {

    // 对消费者统一返回的中性提示语，避免暴露“订单不存在”还是“属于其他用户”
    public static final String UNAUTHORIZED_OR_NOT_FOUND_MSG = "未查询到与您当前账号关联的该订单信息";

    private final CustomerOrderRepository orderRepository;
    private final SessionMemoryService sessionMemoryService;

    /**
     * 查询当前登录用户自己的订单列表，可选按商品名称关键字模糊匹配
     */
    public List<CustomerOrder> listOrdersForUser(String userId, String productKeyword) {
        List<CustomerOrder> orders = orderRepository.findByUserIdOrderByCreatedAtDesc(userId);
        if (productKeyword == null || productKeyword.isBlank()) {
            return orders;
        }
        String kw = productKeyword.trim().toLowerCase();
        List<CustomerOrder> filtered = orders.stream()
                .filter(o -> o.getProductName().toLowerCase().contains(kw))
                .toList();
        // 当口语关键词未精确命中商品名时，回退返回该用户近期全部订单供其挑选确认
        return filtered.isEmpty() ? orders : filtered;
    }

    /**
     * 根据订单号查询订单并强制校验归属权（核心权限隔离护栏）
     */
    public Optional<CustomerOrder> findOrderWithOwnershipCheck(
            String rawOrderNo,
            String currentUserId,
            String toolName,
            TurnTraceContext trace
    ) {
        String orderNo = rawOrderNo == null ? "" : rawOrderNo.trim().toUpperCase();
        trace.putSlot("orderNo", orderNo);

        Optional<CustomerOrder> opt = orderRepository.findById(orderNo);
        if (opt.isEmpty()) {
            trace.addStep("身份与订单归属校验", toolName, RiskDecision.BLOCKED,
                    "未找到订单 " + orderNo + "，统一返回未关联提示以防探测");
            return Optional.empty();
        }

        CustomerOrder order = opt.get();
        if (!order.getUserId().equals(currentUserId)) {
            // 记录一次越权拦截指标，但对外仍返回统一文案，屏蔽订单存在性
            sessionMemoryService.incrementBlockedRiskCount();
            trace.addStep("跨账号越权拦截", toolName, RiskDecision.BLOCKED,
                    "越权拦截：订单 " + orderNo + " 归属 " + order.getUserId()
                            + "，与当前登录账号 " + currentUserId + " 不匹配，已屏蔽订单存在性");
            return Optional.empty();
        }

        trace.addStep("身份与订单归属校验", toolName, RiskDecision.PASS,
                "校验通过：订单 " + orderNo + " 归属当前账号 " + currentUserId);
        return Optional.of(order);
    }
}
