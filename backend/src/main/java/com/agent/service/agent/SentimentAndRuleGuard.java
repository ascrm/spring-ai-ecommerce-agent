package com.agent.service.agent;

import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 人机协同前置规则守卫：在调用大模型前优先拦截显式转人工与强烈负面情绪
 */
@Component
public class SentimentAndRuleGuard {

    // 显式转人工或投诉关键词
    private static final List<String> EXPLICIT_HANDOFF_KEYWORDS = List.of(
            "转人工", "人工客服", "找人工", "找真人", "真人客服", "人工坐席", "我要投诉", "投诉你们", "人工处理"
    );

    // 强烈不满、愤怒或辱骂倾向关键词
    private static final List<String> STRONG_NEGATIVE_KEYWORDS = List.of(
            "垃圾", "骗子", "太差劲", "气死", "差评", "坑人", "瞎扯", "什么破", "态度恶劣", "受够了", "投诉到底", "黑店", "滚"
    );

    /**
     * 判断用户输入是否明确要求转人工或投诉
     */
    public boolean isExplicitHandoffRequest(String message) {
        if (message == null || message.isBlank()) {
            return false;
        }
        String lower = message.toLowerCase();
        return EXPLICIT_HANDOFF_KEYWORDS.stream().anyMatch(lower::contains);
    }

    /**
     * 判断用户输入是否包含强烈负面情绪
     */
    public boolean isStrongNegativeEmotion(String message) {
        if (message == null || message.isBlank()) {
            return false;
        }
        String lower = message.toLowerCase();
        return STRONG_NEGATIVE_KEYWORDS.stream().anyMatch(lower::contains);
    }
}
