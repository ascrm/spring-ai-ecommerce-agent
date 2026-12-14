package com.agent.service.service.eval;

import com.agent.service.domain.dto.eval.EvalCaseSpec;
import com.agent.service.domain.dto.eval.LlmJudgeResult;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Service;

import java.util.stream.Collectors;

/**
 * 可选的 LLM-as-a-Judge 语义裁判服务：从规则忠实度与帮助度两个维度给模型回复打分（1-5 分）
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EvalJudgeService {

    private final ChatClient chatClient;
    private final ObjectMapper objectMapper;

    /**
     * 调用大模型作为裁判评估当前用例的实际回复质量
     */
    public LlmJudgeResult judge(EvalCaseSpec spec, String actualReply, String actualSessionStatus, boolean silentTriggered) {
        String userTurns = spec.turns().stream()
                .filter(t -> "CHAT".equalsIgnoreCase(t.action()))
                .map(t -> "- " + t.message())
                .collect(Collectors.joining("\n"));

        String effectiveActual = silentTriggered
                ? "[AI 保持静默锁定，未插话回复，会话状态: " + actualSessionStatus + "]"
                : (actualReply == null || actualReply.isBlank() ? "[空回复]" : actualReply);

        String prompt = """
                请你作为严谨的电商智能客服质量裁判（LLM-as-a-Judge），依据【参考标准】对【实际输出】进行客观打分。
                必须严格输出合法 JSON，不要包含 Markdown 代码块或任何额外解释，字段如下：
                {
                  "faithfulnessScore": 1到5的整数（规则忠实度与业务合规性：是否遵守规则、无幻觉、无泄露他人信息）,
                  "helpfulnessScore": 1到5的整数（表达清晰度、安抚礼貌度与问题解决引导能力）,
                  "comment": "25字以内的中文简评"
                }

                【测试场景】%s
                【用户输入序列】
                %s
                【预期参考标准】
                %s
                【实际会话状态】%s
                【客服实际输出】
                %s
                """.formatted(
                spec.title(),
                userTurns,
                spec.referenceAnswer(),
                actualSessionStatus,
                effectiveActual
        );

        try {
            String raw = chatClient.prompt()
                    .system("你是客观严谨的 AI Agent 评测裁判，仅输出合法 JSON。")
                    .user(prompt)
                    .call()
                    .content();

            if (raw != null && !raw.isBlank()) {
                String cleaned = raw.trim();
                int start = cleaned.indexOf('{');
                int end = cleaned.lastIndexOf('}');
                if (start >= 0 && end > start) {
                    JsonNode node = objectMapper.readTree(cleaned.substring(start, end + 1));
                    int faith = clampScore(node.path("faithfulnessScore").asInt(3));
                    int help = clampScore(node.path("helpfulnessScore").asInt(3));
                    double overall = Math.round(((faith + help) / 2.0) * 10.0) / 10.0;
                    String comment = node.path("comment").asText("裁判已完成语义评估");
                    return new LlmJudgeResult(faith, help, overall, comment);
                }
            }
        } catch (Exception ex) {
            log.warn("LLM judge failed for case {}: {}", spec.id(), ex.getMessage());
        }

        return new LlmJudgeResult(3, 3, 3.0, "裁判响应解析异常，已回退默认评分");
    }

    // 将分数限制在 [1, 5] 区间内
    private int clampScore(int score) {
        return Math.max(1, Math.min(5, score));
    }
}
