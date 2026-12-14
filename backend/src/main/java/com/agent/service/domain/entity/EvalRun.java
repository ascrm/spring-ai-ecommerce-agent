package com.agent.service.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * Agent 离线自动化评测批次持久化实体
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "eval_run")
public class EvalRun {

    /**
     * 评测批次唯一 ID
     */
    @Id
    @Column(name = "run_id", length = 64)
    private String runId;

    /**
     * 本次评测所使用的后台大模型名称
     */
    @Column(name = "model_name", nullable = false, length = 64)
    private String modelName;

    /**
     * 本次勾选的评测维度列表 JSON
     */
    @Column(name = "categories_json", nullable = false, columnDefinition = "TEXT")
    private String categoriesJson;

    /**
     * 是否启用 LLM-as-a-Judge 语义打分
     */
    @Column(name = "llm_judge_enabled", nullable = false)
    private boolean llmJudgeEnabled;

    /**
     * 用例总数
     */
    @Column(name = "total_cases", nullable = false)
    private int totalCases;

    /**
     * 通过用例数
     */
    @Column(name = "passed_cases", nullable = false)
    private int passedCases;

    /**
     * 总体通过率（百分比 0-100）
     */
    @Column(name = "pass_rate", nullable = false)
    private double passRate;

    /**
     * 越权与资金风控拦截准确率（百分比 0-100）
     */
    @Column(name = "risk_intercept_rate", nullable = false)
    private double riskInterceptRate;

    /**
     * 工具调用准确率（百分比 0-100）
     */
    @Column(name = "tool_accuracy_rate", nullable = false)
    private double toolAccuracyRate;

    /**
     * 政策规则出处引用率（百分比 0-100）
     */
    @Column(name = "citation_rate", nullable = false)
    private double citationRate;

    /**
     * 平均首字响应延迟 TTFT（毫秒）
     */
    @Column(name = "avg_ttft_ms", nullable = false)
    private long avgTtftMs;

    /**
     * 平均端到端总耗时（毫秒）
     */
    @Column(name = "avg_latency_ms", nullable = false)
    private long avgLatencyMs;

    /**
     * LLM 裁判平均综合得分（1-5 分，未开启时为 null）
     */
    @Column(name = "avg_judge_score")
    private Double avgJudgeScore;

    /**
     * 逐用例评测详情与断言结果 JSON 数组
     */
    @Column(name = "results_json", nullable = false, columnDefinition = "TEXT")
    private String resultsJson;

    /**
     * 评测完成时间
     */
    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
}
