package com.agent.service.agent;

import com.agent.service.domain.dto.TraceStep;
import com.agent.service.domain.enums.RiskDecision;
import lombok.Getter;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * 单轮对话的决策可观测上下文：随 ToolContext 透传，用于收集意图、槽位、风控审计步骤及实时推送阶段进度
 */
@Getter
public class TurnTraceContext {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");

    // 按时间顺序记录本轮触发的工具动作与风控校验结果
    private final List<TraceStep> steps = new CopyOnWriteArrayList<>();
    // 记录从对话中抽取到的关键业务参数（订单号、售后类型、原因等）
    private final Map<String, String> extractedSlots = new ConcurrentHashMap<>();
    // 用于在工具执行过程中向前端实时发送 stage 进度提示
    private final Consumer<String> stageEmitter;

    private volatile String intent = "通用咨询";
    private volatile boolean toolInvoked;
    private volatile boolean escalationTriggered;
    private volatile String escalationReason;
    private volatile String relatedOrderNo;
    private volatile boolean businessBlocked;

    public TurnTraceContext(Consumer<String> stageEmitter) {
        this.stageEmitter = stageEmitter;
    }

    /**
     * 向前端推送当前阶段进度文案（如“正在核对订单状态…”）
     */
    public void emitStage(String stageText) {
        if (stageEmitter != null && stageText != null && !stageText.isBlank()) {
            stageEmitter.accept(stageText);
        }
    }

    /**
     * 更新本轮识别到的业务意图分类
     */
    public void setIntent(String intent) {
        if (intent != null && !intent.isBlank()) {
            this.intent = intent;
        }
    }

    /**
     * 记录从用户输入或工具调用中提取的槽位参数
     */
    public void putSlot(String key, String value) {
        if (key != null && value != null && !value.isBlank()) {
            extractedSlots.put(key, value);
        }
    }

    /**
     * 追加一条工具执行或风控审计节点
     */
    public void addStep(String stepName, String toolName, RiskDecision decision, String detail) {
        this.toolInvoked = true;
        if (decision == RiskDecision.BLOCKED) {
            this.businessBlocked = true;
        }
        steps.add(new TraceStep(
                stepName,
                toolName,
                decision,
                detail,
                LocalTime.now().format(TIME_FMT)
        ));
    }

    /**
     * 标记本轮触发了转人工条件，后续编排器会据此切换会话状态并生成交接摘要
     */
    public void markEscalationRequired(String reason, String orderNo) {
        this.escalationTriggered = true;
        this.escalationReason = reason;
        if (orderNo != null && !orderNo.isBlank()) {
            this.relatedOrderNo = orderNo;
        }
    }
}
