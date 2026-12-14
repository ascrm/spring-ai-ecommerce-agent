package com.agent.service.service;

import com.agent.service.agent.TurnTraceContext;
import com.agent.service.domain.dto.HandoffSummary;
import com.agent.service.domain.dto.TraceStep;
import com.agent.service.domain.entity.ChatMessage;
import com.agent.service.domain.entity.CustomerAccount;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * 人工交接摘要生成服务：转人工瞬间提炼一页式结构化 6 要素交接卡片（含大模型解析与确定性兜底）
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class HandoffSummaryService {

    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final ChatClient chatClient;
    private final ObjectMapper objectMapper;

    @Value("${spring.ai.openai.api-key:}")
    private String apiKey;

    /**
     * 提炼结构化交接摘要：优先调用大模型总结核心诉求/情绪/安抚话术，异常时自动降级确定性模板
     */
    public HandoffSummary generateSummary(
            CustomerAccount account,
            List<ChatMessage> history,
            TurnTraceContext trace,
            String triggerReason
    ) {
        String orderNo = resolveOrderNo(trace);
        List<String> executedActions = trace.getSteps().stream()
                .map(TraceStep::detail)
                .toList();
        if (executedActions.isEmpty()) {
            executedActions = List.of(triggerReason);
        }

        if (apiKey != null && !apiKey.isBlank() && !"your-api-key-here".equals(apiKey)) {
            try {
                String prompt = buildPrompt(account, orderNo, history, executedActions, triggerReason);
                String raw = chatClient.prompt()
                        .system("你是电商客服交接摘要助手，必须严格输出合法 JSON 对象，不要包含 Markdown 代码块或任何多余解释。")
                        .user(prompt)
                        .call()
                        .content();
                HandoffSummary parsed = parseLlmSummary(raw, account, orderNo, executedActions, triggerReason);
                if (parsed != null) {
                    return parsed;
                }
            } catch (Exception ex) {
                log.warn("LLM handoff summary generation failed, using deterministic fallback: {}", ex.getMessage());
            }
        }

        return buildDeterministicFallback(account, orderNo, history, executedActions, triggerReason);
    }

    // 组装供摘要模型提取的近期对话与风控动作上下文
    private String buildPrompt(
            CustomerAccount account,
            String orderNo,
            List<ChatMessage> history,
            List<String> executedActions,
            String triggerReason
    ) {
        StringBuilder conv = new StringBuilder();
        int fromIdx = Math.max(0, history.size() - 8);
        for (int i = fromIdx; i < history.size(); i++) {
            ChatMessage m = history.get(i);
            conv.append(m.getSenderRole().name()).append(": ").append(m.getContent()).append("\n");
        }
        return """
                请根据以下客服对话记录和风控动作，生成一页式结构化人工交接摘要 JSON，字段必须严格为：
                {
                  "coreAppeal": "一句话概括消费者核心诉求",
                  "userEmotion": "平静理性 / 略显焦急 / 强烈不满",
                  "recommendedOpening": "推荐人工客服发送的第一句安抚与接手话术"
                }

                消费者账号：%s（%s）
                关联订单号：%s
                触发转人工原因：%s
                系统已执行动作：%s
                近期对话记录：
                %s
                """.formatted(
                account.getDisplayName(), account.getUserId(),
                orderNo, triggerReason,
                String.join("；", executedActions),
                conv.toString()
        );
    }

    // 容错提取模型返回的 JSON 片段并转换为 HandoffSummary
    private HandoffSummary parseLlmSummary(
            String raw,
            CustomerAccount account,
            String orderNo,
            List<String> executedActions,
            String triggerReason
    ) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            String cleaned = raw.trim();
            int start = cleaned.indexOf('{');
            int end = cleaned.lastIndexOf('}');
            if (start < 0 || end <= start) {
                return null;
            }
            cleaned = cleaned.substring(start, end + 1);
            var node = objectMapper.readTree(cleaned);
            String coreAppeal = node.path("coreAppeal").asText("");
            String userEmotion = node.path("userEmotion").asText("焦急待处理");
            String recommendedOpening = node.path("recommendedOpening").asText("");
            if (coreAppeal.isBlank() || recommendedOpening.isBlank()) {
                return null;
            }
            return new HandoffSummary(
                    account.getDisplayName() + " (" + account.getUserId() + ")",
                    orderNo,
                    coreAppeal,
                    executedActions,
                    userEmotion,
                    recommendedOpening,
                    triggerReason,
                    LocalDateTime.now().format(FMT)
            );
        } catch (Exception ex) {
            return null;
        }
    }

    // 当大模型不可用或 JSON 解析失败时，按规则拼装保底交接摘要，确保交接卡片必出
    private HandoffSummary buildDeterministicFallback(
            CustomerAccount account,
            String orderNo,
            List<ChatMessage> history,
            List<String> executedActions,
            String triggerReason
    ) {
        String lastUserMsg = history.stream()
                .filter(m -> m.getSenderRole().name().equals("USER"))
                .reduce((first, second) -> second)
                .map(ChatMessage::getContent)
                .orElse("消费者请求售后或人工协助");

        String emotion = triggerReason.contains("情绪") ? "强烈不满（连续负面情绪）" : "关注处理进度 / 略显焦急";
        String opening = "您好 " + account.getDisplayName()
                + "，我是专属人工客服专员，已收到系统同步的记录"
                + ("未指定".equals(orderNo) ? "" : "（订单 " + orderNo + "）")
                + "，马上为您加急核实并处理！";

        return new HandoffSummary(
                account.getDisplayName() + " (" + account.getUserId() + ")",
                orderNo,
                lastUserMsg.length() > 80 ? lastUserMsg.substring(0, 80) + "..." : lastUserMsg,
                executedActions,
                emotion,
                opening,
                triggerReason,
                LocalDateTime.now().format(FMT)
        );
    }

    private String resolveOrderNo(TurnTraceContext trace) {
        if (trace.getRelatedOrderNo() != null && !trace.getRelatedOrderNo().isBlank()) {
            return trace.getRelatedOrderNo();
        }
        String slotOrder = trace.getExtractedSlots().get("orderNo");
        return (slotOrder != null && !slotOrder.isBlank()) ? slotOrder : "未指定";
    }
}
