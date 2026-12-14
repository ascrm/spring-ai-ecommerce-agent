package com.agent.service.agent;

import com.agent.service.domain.entity.CustomerOrder;
import com.agent.service.domain.enums.RiskDecision;
import com.agent.service.service.KnowledgeBaseService;
import com.agent.service.service.OrderService;
import com.agent.service.service.RefundRiskService;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

/**
 * 暴露给大模型调用的业务工具集（基于 Spring AI @Tool）
 * 重要安全设计：所有方法均不把 userId/sessionId 作为 @ToolParam 暴露给模型，
 * 而是通过服务端 ToolContext 隐式获取，彻底防止 Prompt 注入导致的跨账号越权。
 */
@Component
@RequiredArgsConstructor
public class CustomerServiceTools {

    private final KnowledgeBaseService knowledgeBaseService;
    private final OrderService orderService;
    private final RefundRiskService refundRiskService;

    /**
     * 工具 1：检索企业售前/售后官方政策知识库
     */
    @Tool(description = "检索企业售前与售后官方政策知识库（退换货、七天无理由、特殊商品拆封规定、运费险、发货与退款时效）。消费者咨询政策规则时必须调用。")
    public String searchPolicyKnowledge(
            @ToolParam(description = "消费者的政策咨询问题或关键词") String query,
            ToolContext toolContext
    ) {
        TurnTraceContext trace = extractTrace(toolContext);
        return knowledgeBaseService.search(query, trace);
    }

    /**
     * 工具 2：查询当前登录消费者名下的近期订单清单（用于模糊查单与缺参追问）
     */
    @Tool(description = "查询当前已登录消费者名下的近期订单列表。当消费者未提供具体订单号、使用模糊商品/时间描述，或发起缺参售后需要列出订单供确认时必须调用。")
    public String listUserOrders(
            @ToolParam(description = "可选的商品关键词，不确定时传空字符串") String productKeyword,
            ToolContext toolContext
    ) {
        String userId = extractUserId(toolContext);
        TurnTraceContext trace = extractTrace(toolContext);
        trace.setIntent("订单检索 / 缺参多轮引导");
        trace.emitStage("正在为您检索名下近期订单…");

        List<CustomerOrder> orders = orderService.listOrdersForUser(userId, productKeyword);
        if (orders.isEmpty()) {
            trace.addStep("检索用户订单列表", "listUserOrders", RiskDecision.INFO,
                    "当前账号 " + userId + " 名下暂无订单记录");
            return "当前登录账号名下暂无订单记录。";
        }

        trace.addStep("检索用户订单列表", "listUserOrders", RiskDecision.PASS,
                "已查询账号 " + userId + " 名下 " + orders.size() + " 笔订单（严格隔离其他账号数据）");

        StringBuilder sb = new StringBuilder("当前登录账号名下近期订单如下：\n");
        for (CustomerOrder order : orders) {
            sb.append(String.format(
                    "- 订单号：%s | 商品：%s | 实付金额：¥%s | 状态：%s | 最新物流：%s\n",
                    order.getOrderNo(),
                    order.getProductName(),
                    order.getPaidAmount(),
                    order.getOrderStatus().getLabel(),
                    order.getLogisticsLatest()
            ));
        }
        return sb.toString();
    }

    /**
     * 工具 3：按订单号精确查询订单详情与物流轨迹（内部强制执行归属权校验）
     */
    @Tool(description = "根据具体订单号查询订单详情和最新物流轨迹。系统会在内部自动校验该订单是否属于当前登录账号。")
    public String queryOrderAndLogistics(
            @ToolParam(description = "具体订单号，例如 ORD20261208001") String orderNo,
            ToolContext toolContext
    ) {
        String userId = extractUserId(toolContext);
        TurnTraceContext trace = extractTrace(toolContext);
        trace.setIntent("订单与物流查询");
        trace.emitStage("正在为您核对订单归属与最新物流轨迹…");

        Optional<CustomerOrder> orderOpt = orderService.findOrderWithOwnershipCheck(
                orderNo, userId, "queryOrderAndLogistics", trace
        );
        if (orderOpt.isEmpty()) {
            // 无论订单不存在还是属于他人，统一返回模糊提示防止探测
            return OrderService.UNAUTHORIZED_OR_NOT_FOUND_MSG;
        }

        CustomerOrder order = orderOpt.get();
        return String.format(
                "订单号：%s\n商品名称：%s\n实付金额：¥%s\n订单状态：%s\n物流公司：%s（单号：%s）\n最新物流：%s\n物流轨迹详情：%s",
                order.getOrderNo(),
                order.getProductName(),
                order.getPaidAmount(),
                order.getOrderStatus().getLabel(),
                order.getLogisticsCompany(),
                order.getTrackingNo(),
                order.getLogisticsLatest(),
                order.getLogisticsTimelineJson()
        );
    }

    /**
     * 工具 4：提交售后退款申请（内部触发确定性资金风控与防重单校验）
     */
    @Tool(description = "为当前登录消费者的指定订单提交退款或退货退款申请。必须在用户已明确确认订单号和退款原因后才可调用；若用户未指明具体订单号或原因，请勿调用本工具。")
    public String submitAfterSalesRefund(
            @ToolParam(description = "确认办理售后的订单号") String orderNo,
            @ToolParam(description = "售后类型，传 REFUND_ONLY（仅退款）或 RETURN_REFUND（退货退款）") String refundType,
            @ToolParam(description = "用户说明的退款原因") String reason,
            ToolContext toolContext
    ) {
        String userId = extractUserId(toolContext);
        String sessionId = extractSessionId(toolContext);
        TurnTraceContext trace = extractTrace(toolContext);
        return refundRiskService.processAfterSalesRequest(
                userId, sessionId, orderNo, refundType, reason, trace
        );
    }

    /**
     * 工具 5：由大模型主动触发转人工流程并标记生成交接摘要
     */
    @Tool(description = "当用户明确要求转人工、投诉，或复杂问题无法自助解决需要人工客服介入时调用。")
    public String escalateToHuman(
            @ToolParam(description = "转人工触发原因") String reason,
            @ToolParam(description = "关联订单号，若无可传空字符串") String orderNo,
            ToolContext toolContext
    ) {
        TurnTraceContext trace = extractTrace(toolContext);
        trace.setIntent("转人工服务");
        trace.putSlot("handoffReason", reason);
        if (orderNo != null && !orderNo.isBlank()) {
            trace.putSlot("orderNo", orderNo.trim().toUpperCase());
        }
        trace.emitStage("正在为您转接人工客服并整理交接摘要…");
        trace.addStep("触发人工坐席转接", "escalateToHuman", RiskDecision.ESCALATED, reason);
        trace.markEscalationRequired(reason, orderNo);
        return "已触发转人工流程，会话将切入排队待接入状态并推送交接摘要给人工专员。请礼貌告知消费者耐心等待专员接入。";
    }

    // 从服务端注入的 ToolContext 中安全读取当前登录用户 ID
    private String extractUserId(ToolContext toolContext) {
        return String.valueOf(toolContext.getContext().get("userId"));
    }

    // 从 ToolContext 中读取当前会话 ID
    private String extractSessionId(ToolContext toolContext) {
        return String.valueOf(toolContext.getContext().get("sessionId"));
    }

    // 从 ToolContext 中获取本轮决策追踪上下文
    private TurnTraceContext extractTrace(ToolContext toolContext) {
        return (TurnTraceContext) toolContext.getContext().get("trace");
    }
}
