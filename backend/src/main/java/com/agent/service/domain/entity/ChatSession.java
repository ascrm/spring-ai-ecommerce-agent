package com.agent.service.domain.entity;

import com.agent.service.domain.enums.SessionStatus;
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

import java.time.LocalDateTime;

/**
 * 人机协同客服会话实体
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "chat_session")
public class ChatSession {

    /**
     * 会话唯一标识
     */
    @Id
    @Column(name = "session_id", length = 64)
    private String sessionId;

    /**
     * 所属消费者用户 ID
     */
    @Column(name = "user_id", nullable = false, length = 64)
    private String userId;

    /**
     * 四态生命周期状态（AI 接待中 / 排队待接入 / 人工接管中 / 已结束）
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private SessionStatus status;

    /**
     * 连续强烈负面情绪轮次计数（达 2 轮自动升级转人工）
     */
    @Column(name = "negative_turns", nullable = false)
    private int negativeTurns;

    /**
     * 连续能力兜底失败轮次计数（达 2 轮自动升级转人工）
     */
    @Column(name = "fallback_turns", nullable = false)
    private int fallbackTurns;

    /**
     * 转人工时生成的一页式结构化交接摘要 JSON
     */
    @Column(name = "handoff_summary_json", columnDefinition = "TEXT")
    private String handoffSummaryJson;

    /**
     * 最近一轮决策透视追踪快照 JSON
     */
    @Column(name = "last_trace_json", columnDefinition = "TEXT")
    private String lastTraceJson;

    /**
     * 累计 AI 回复轮次
     */
    @Column(name = "total_ai_turns", nullable = false)
    private int totalAiTurns;

    /**
     * 累计 AI 响应耗时（毫秒）
     */
    @Column(name = "total_latency_ms", nullable = false)
    private long totalLatencyMs;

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
