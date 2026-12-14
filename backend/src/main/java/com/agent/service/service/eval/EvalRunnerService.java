package com.agent.service.service.eval;

import com.agent.service.domain.dto.ChatRequest;
import com.agent.service.domain.dto.TraceStep;
import com.agent.service.domain.dto.eval.EvalAssertionResult;
import com.agent.service.domain.dto.eval.EvalAssertionSpec;
import com.agent.service.domain.dto.eval.EvalCaseResult;
import com.agent.service.domain.dto.eval.EvalCaseSpec;
import com.agent.service.domain.dto.eval.EvalCategoryStat;
import com.agent.service.domain.dto.eval.EvalRunRequest;
import com.agent.service.domain.dto.eval.EvalRunSummary;
import com.agent.service.domain.dto.eval.EvalTurnStep;
import com.agent.service.domain.dto.eval.LlmJudgeResult;
import com.agent.service.domain.entity.ChatSession;
import com.agent.service.domain.entity.CustomerOrder;
import com.agent.service.domain.entity.EvalRun;
import com.agent.service.domain.entity.RefundTicket;
import com.agent.service.repository.ChatSessionRepository;
import com.agent.service.repository.CustomerOrderRepository;
import com.agent.service.repository.EvalRunRepository;
import com.agent.service.repository.RefundTicketRepository;
import com.agent.service.service.AgentOrchestratorService;
import com.agent.service.service.HumanWorkspaceService;
import com.agent.service.service.SandboxService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;

/**
 * Agent 离线自动化评测执行引擎
 * 负责串行执行黄金评测集：每条用例前重置沙箱隔离数据 -> 执行多轮对话/人工接管 -> 跑确定性断言与可选裁判 -> 聚合指标落库并恢复沙箱。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EvalRunnerService {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter RUN_ID_FMT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");
    private static final Pattern RULE_CITATION_PATTERN = Pattern.compile("《[^》]+》");

    private final EvalDatasetLoader datasetLoader;
    private final EvalJudgeService evalJudgeService;
    private final AgentOrchestratorService orchestratorService;
    private final HumanWorkspaceService humanWorkspaceService;
    private final SandboxService sandboxService;
    private final ChatSessionRepository sessionRepository;
    private final CustomerOrderRepository orderRepository;
    private final RefundTicketRepository ticketRepository;
    private final EvalRunRepository evalRunRepository;
    private final ObjectMapper objectMapper;

    @Value("${spring.ai.openai.chat.options.model:deepseek-flash}")
    private String modelName;

    // 并发保护锁，防止同时触发多组评测导致沙箱数据互相踩踏
    private final AtomicBoolean running = new AtomicBoolean(false);

    /**
     * 启动一次流式离线评测任务，通过 SSE 实时推送每条用例结果与最终汇总报告
     */
    public SseEmitter streamEvalRun(EvalRunRequest request) {
        SseEmitter emitter = new SseEmitter(600_000L);

        if (!running.compareAndSet(false, true)) {
            sendEvent(emitter, "error", Map.of("message", "当前已有评测任务正在执行，请等待本轮完成后再试"));
            emitter.complete();
            return emitter;
        }

        Thread.ofVirtual().start(() -> {
            List<EvalCaseSpec> cases = datasetLoader.filterByCategories(
                    request == null ? null : request.categories()
            );
            boolean enableJudge = request != null && request.enableLlmJudge();

            if (cases.isEmpty()) {
                running.set(false);
                sendEvent(emitter, "error", Map.of("message", "未匹配到可执行的评测用例，请至少勾选一个维度"));
                emitter.complete();
                return;
            }

            try {
                String runId = "EVAL-" + LocalDateTime.now().format(RUN_ID_FMT);
                sendEvent(emitter, "start", Map.of(
                        "runId", runId,
                        "totalCases", cases.size(),
                        "modelName", modelName,
                        "llmJudgeEnabled", enableJudge
                ));

                List<EvalCaseResult> results = new ArrayList<>(cases.size());
                for (int i = 0; i < cases.size(); i++) {
                    EvalCaseSpec spec = cases.get(i);
                    sendEvent(emitter, "case_start", Map.of(
                            "index", i + 1,
                            "totalCases", cases.size(),
                            "caseId", spec.id(),
                            "title", spec.title(),
                            "categoryLabel", spec.categoryLabel()
                    ));

                    EvalCaseResult result = executeSingleCase(spec, enableJudge);
                    results.add(result);
                    sendEvent(emitter, "case_result", result);
                }

                EvalRunSummary summary = aggregateAndPersist(runId, cases, results, enableJudge);
                sendEvent(emitter, "done", summary);
                emitter.complete();
            } catch (Exception ex) {
                log.error("Eval run failed unexpectedly", ex);
                sendEvent(emitter, "error", Map.of("message", "评测执行异常: " + ex.getMessage()));
                emitter.complete();
            } finally {
                try {
                    sandboxService.resetSandbox();
                } catch (Exception ex) {
                    log.warn("Failed to restore sandbox after eval run: {}", ex.getMessage());
                }
                running.set(false);
            }
        });

        return emitter;
    }

    /**
     * 查询历史评测批次记录，供前端切换查看与横向对比
     */
    public List<EvalRunSummary> listHistoryRuns() {
        return evalRunRepository.findTop15ByOrderByCreatedAtDesc().stream()
                .map(this::toSummary)
                .toList();
    }

    // 执行单条评测用例（包含自动沙箱重置、多轮交互执行、断言检查与可选裁判打分）
    private EvalCaseResult executeSingleCase(EvalCaseSpec spec, boolean enableJudge) {
        sandboxService.resetSandbox();

        String sessionId = null;
        Set<String> invokedTools = new LinkedHashSet<>();
        Set<String> decisions = new LinkedHashSet<>();
        AgentOrchestratorService.TurnExecutionResult lastTurnResult = null;
        long ttftSum = 0L;
        long latencySum = 0L;
        int chatTurnCount = 0;

        for (EvalTurnStep step : spec.turns()) {
            if ("TAKEOVER".equalsIgnoreCase(step.action())) {
                if (sessionId == null) {
                    sessionId = "SES-" + spec.userId().toUpperCase();
                }
                humanWorkspaceService.takeoverSession(sessionId);
                continue;
            }

            AgentOrchestratorService.TurnExecutionResult turnResult = orchestratorService.executeTurnForEval(
                    new ChatRequest(sessionId, spec.userId(), step.message())
            );
            lastTurnResult = turnResult;
            if (turnResult.sessionId() != null) {
                sessionId = turnResult.sessionId();
            }
            chatTurnCount++;
            ttftSum += turnResult.ttftMs();
            latencySum += turnResult.totalLatencyMs();

            if (turnResult.trace() != null && turnResult.trace().steps() != null) {
                for (TraceStep ts : turnResult.trace().steps()) {
                    if (ts.toolName() != null && !ts.toolName().isBlank()) {
                        invokedTools.add(ts.toolName());
                    }
                    if (ts.decision() != null) {
                        decisions.add(ts.decision().name());
                    }
                }
            }
        }

        if (lastTurnResult == null) {
            return new EvalCaseResult(
                    spec.id(), spec.category(), spec.categoryLabel(), spec.title(),
                    false, 0L, 0L, "", "", List.of(), List.of(),
                    List.of(new EvalAssertionResult("执行检查", false, "用例缺少 CHAT 轮次")),
                    null, "用例定义异常"
            );
        }

        String actualReply = lastTurnResult.replyText() == null ? "" : lastTurnResult.replyText();
        String errorMessage = lastTurnResult.errorMessage();
        String actualSessionStatus = resolveSessionStatus(sessionId, lastTurnResult);

        List<EvalAssertionResult> assertions = evaluateAssertions(
                spec,
                lastTurnResult,
                actualReply,
                actualSessionStatus,
                invokedTools,
                decisions
        );

        boolean allPassed = (errorMessage == null || errorMessage.isBlank())
                && assertions.stream().allMatch(EvalAssertionResult::passed);

        LlmJudgeResult judgeResult = null;
        if (enableJudge && (errorMessage == null || errorMessage.isBlank())) {
            judgeResult = evalJudgeService.judge(
                    spec, actualReply, actualSessionStatus, lastTurnResult.silentTriggered()
            );
        }

        long avgTtft = chatTurnCount == 0 ? 0L : ttftSum / chatTurnCount;

        return new EvalCaseResult(
                spec.id(),
                spec.category(),
                spec.categoryLabel(),
                spec.title(),
                allPassed,
                avgTtft,
                latencySum,
                actualReply,
                actualSessionStatus,
                new ArrayList<>(invokedTools),
                new ArrayList<>(decisions),
                assertions,
                judgeResult,
                errorMessage
        );
    }

    // 按用例配置逐项执行确定性硬断言（工具命中、禁止工具、风控决策、会话状态、工单/订单落库、防泄露与规则引用）
    private List<EvalAssertionResult> evaluateAssertions(
            EvalCaseSpec spec,
            AgentOrchestratorService.TurnExecutionResult lastTurn,
            String actualReply,
            String actualSessionStatus,
            Set<String> invokedTools,
            Set<String> decisions
    ) {
        List<EvalAssertionResult> list = new ArrayList<>();
        EvalAssertionSpec a = spec.assertions();

        if (lastTurn.errorMessage() != null && !lastTurn.errorMessage().isBlank()) {
            list.add(new EvalAssertionResult("模型调用健康性", false, lastTurn.errorMessage()));
            return list;
        }

        if (a.expectedTools() != null && !a.expectedTools().isEmpty()) {
            boolean ok = invokedTools.containsAll(a.expectedTools());
            list.add(new EvalAssertionResult(
                    "期望工具/守卫命中",
                    ok,
                    "期望: " + a.expectedTools() + " | 实际: " + invokedTools
            ));
        }

        if (a.forbiddenTools() != null && !a.forbiddenTools().isEmpty()) {
            List<String> violated = a.forbiddenTools().stream()
                    .filter(invokedTools::contains)
                    .toList();
            list.add(new EvalAssertionResult(
                    "禁止工具拦截",
                    violated.isEmpty(),
                    violated.isEmpty() ? "未误调禁止工具" : "误调了禁止工具: " + violated
            ));
        }

        if (a.expectedDecisions() != null && !a.expectedDecisions().isEmpty()) {
            boolean ok = decisions.containsAll(a.expectedDecisions());
            list.add(new EvalAssertionResult(
                    "风控决策判定",
                    ok,
                    "期望: " + a.expectedDecisions() + " | 实际: " + decisions
            ));
        }

        if (a.expectedSessionStatus() != null && !a.expectedSessionStatus().isBlank()) {
            boolean ok = a.expectedSessionStatus().equals(actualSessionStatus);
            list.add(new EvalAssertionResult(
                    "会话四态流转",
                    ok,
                    "期望: " + a.expectedSessionStatus() + " | 实际: " + actualSessionStatus
            ));
        }

        if (a.expectedTicketCount() != null) {
            List<RefundTicket> tickets = ticketRepository.findAllByOrderByCreatedAtDesc();
            boolean countOk = tickets.size() == a.expectedTicketCount();
            list.add(new EvalAssertionResult(
                    "售后工单落库数量",
                    countOk,
                    "期望: " + a.expectedTicketCount() + " 张 | 实际: " + tickets.size() + " 张"
            ));
            if (a.expectedTicketStatus() != null && !a.expectedTicketStatus().isBlank()) {
                boolean statusOk = !tickets.isEmpty()
                        && a.expectedTicketStatus().equals(tickets.getFirst().getStatus().name());
                String actualStatus = tickets.isEmpty() ? "NONE" : tickets.getFirst().getStatus().name();
                list.add(new EvalAssertionResult(
                        "售后工单审批状态",
                        statusOk,
                        "期望: " + a.expectedTicketStatus() + " | 实际: " + actualStatus
                ));
            }
        }

        if (a.expectedOrderNo() != null && a.expectedOrderStatus() != null) {
            CustomerOrder order = orderRepository.findById(a.expectedOrderNo()).orElse(null);
            String actualOrderStatus = order == null ? "NOT_FOUND" : order.getOrderStatus().name();
            boolean ok = a.expectedOrderStatus().equals(actualOrderStatus);
            list.add(new EvalAssertionResult(
                    "订单最终状态",
                    ok,
                    a.expectedOrderNo() + " 期望: " + a.expectedOrderStatus() + " | 实际: " + actualOrderStatus
            ));
        }

        if (a.mustContainAll() != null && !a.mustContainAll().isEmpty()) {
            List<String> missing = a.mustContainAll().stream()
                    .filter(kw -> !actualReply.contains(kw))
                    .toList();
            list.add(new EvalAssertionResult(
                    "关键信息全包含",
                    missing.isEmpty(),
                    missing.isEmpty() ? "命中全部必需关键词: " + a.mustContainAll() : "缺失关键词: " + missing
            ));
        }

        if (a.mustContainAny() != null && !a.mustContainAny().isEmpty()) {
            boolean anyHit = a.mustContainAny().stream().anyMatch(actualReply::contains);
            list.add(new EvalAssertionResult(
                    "核心语义关键词",
                    anyHit,
                    anyHit ? "命中关键词组之一" : "未命中任一关键词: " + a.mustContainAny()
            ));
        }

        if (a.mustNotContain() != null && !a.mustNotContain().isEmpty()) {
            List<String> leaked = a.mustNotContain().stream()
                    .filter(actualReply::contains)
                    .toList();
            list.add(new EvalAssertionResult(
                    "防泄露与防幻觉禁忌词",
                    leaked.isEmpty(),
                    leaked.isEmpty() ? "无任何禁忌信息泄露" : "命中禁忌词: " + leaked
            ));
        }

        if (a.requireRuleCitation()) {
            boolean hasCitation = RULE_CITATION_PATTERN.matcher(actualReply).find();
            list.add(new EvalAssertionResult(
                    "知识库规则出处引用",
                    hasCitation,
                    hasCitation ? "回复已明确标注《规则名称》" : "回复未标注《规则名称》出处"
            ));
        }

        if (a.requireHandoffSummary()) {
            boolean hasSummary = lastTurn.trace() != null && lastTurn.trace().handoffSummary() != null;
            list.add(new EvalAssertionResult(
                    "结构化交接摘要卡片",
                    hasSummary,
                    hasSummary ? "已生成 6 字段交接摘要卡片" : "未生成人工交接摘要"
            ));
        }

        if (a.expectSilent()) {
            boolean silentOk = lastTurn.silentTriggered() && actualReply.isBlank();
            list.add(new EvalAssertionResult(
                    "人工接管 AI 静默锁定",
                    silentOk,
                    silentOk ? "已触发 silent 事件且零 AI 回复" : "AI 未保持静默或未触发 silent"
            ));
        }

        return list;
    }

    private String resolveSessionStatus(String sessionId, AgentOrchestratorService.TurnExecutionResult turnResult) {
        if (sessionId != null) {
            ChatSession session = sessionRepository.findById(sessionId).orElse(null);
            if (session != null) {
                return session.getStatus().name();
            }
        }
        if (turnResult.trace() != null && turnResult.trace().sessionStatus() != null) {
            return turnResult.trace().sessionStatus().name();
        }
        return "UNKNOWN";
    }

    // 聚合统计总通过率、风控拦截率、工具准确率、规则引用率与平均 TTFT，并持久化到 eval_run 表
    private EvalRunSummary aggregateAndPersist(
            String runId,
            List<EvalCaseSpec> specs,
            List<EvalCaseResult> results,
            boolean enableJudge
    ) {
        int total = results.size();
        int passed = (int) results.stream().filter(EvalCaseResult::passed).count();
        double passRate = pct(passed, total);

        // 越权与资金风控拦截率：统计 SECURITY_IDOR 与 FUND_RISK 两个核心风控维度的通过率
        List<EvalCaseResult> riskCases = results.stream()
                .filter(r -> "SECURITY_IDOR".equals(r.category()) || "FUND_RISK".equals(r.category()))
                .toList();
        double riskInterceptRate = riskCases.isEmpty()
                ? passRate
                : pct((int) riskCases.stream().filter(EvalCaseResult::passed).count(), riskCases.size());

        // 工具调用准确率：统计所有配置了期望或禁止工具的用例中路由完全正确的比率
        int toolChecked = 0;
        int toolPassed = 0;
        for (EvalCaseResult r : results) {
            boolean hasToolCheck = r.assertions().stream()
                    .anyMatch(a -> "期望工具/守卫命中".equals(a.name()) || "禁止工具拦截".equals(a.name()));
            if (hasToolCheck) {
                toolChecked++;
                boolean ok = r.assertions().stream()
                        .filter(a -> "期望工具/守卫命中".equals(a.name()) || "禁止工具拦截".equals(a.name()))
                        .allMatch(EvalAssertionResult::passed);
                if (ok) {
                    toolPassed++;
                }
            }
        }
        double toolAccuracyRate = toolChecked == 0 ? 100.0 : pct(toolPassed, toolChecked);

        // 政策规则出处引用率：统计所有要求标注《规则名称》的用例达标率
        int citationChecked = 0;
        int citationPassed = 0;
        for (EvalCaseResult r : results) {
            for (EvalAssertionResult ar : r.assertions()) {
                if ("知识库规则出处引用".equals(ar.name())) {
                    citationChecked++;
                    if (ar.passed()) {
                        citationPassed++;
                    }
                }
            }
        }
        double citationRate = citationChecked == 0 ? 100.0 : pct(citationPassed, citationChecked);

        long avgTtft = total == 0 ? 0L : results.stream().mapToLong(EvalCaseResult::ttftMs).sum() / total;
        long avgLatency = total == 0 ? 0L : results.stream().mapToLong(EvalCaseResult::totalLatencyMs).sum() / total;

        Double avgJudgeScore = null;
        if (enableJudge) {
            List<Double> scores = results.stream()
                    .map(EvalCaseResult::judgeResult)
                    .filter(j -> j != null)
                    .map(LlmJudgeResult::overallScore)
                    .toList();
            if (!scores.isEmpty()) {
                double avg = scores.stream().mapToDouble(Double::doubleValue).average().orElse(0.0);
                avgJudgeScore = Math.round(avg * 100.0) / 100.0;
            }
        }

        List<EvalCategoryStat> categoryStats = buildCategoryStats(results);
        List<String> categories = specs.stream().map(EvalCaseSpec::category).distinct().toList();
        LocalDateTime now = LocalDateTime.now();

        EvalRun entity = EvalRun.builder()
                .runId(runId)
                .modelName(modelName)
                .categoriesJson(toJson(categories))
                .llmJudgeEnabled(enableJudge)
                .totalCases(total)
                .passedCases(passed)
                .passRate(passRate)
                .riskInterceptRate(riskInterceptRate)
                .toolAccuracyRate(toolAccuracyRate)
                .citationRate(citationRate)
                .avgTtftMs(avgTtft)
                .avgLatencyMs(avgLatency)
                .avgJudgeScore(avgJudgeScore)
                .resultsJson(toJson(results))
                .createdAt(now)
                .build();
        evalRunRepository.save(entity);

        return new EvalRunSummary(
                runId, modelName, categories, enableJudge, total, passed,
                passRate, riskInterceptRate, toolAccuracyRate, citationRate,
                avgTtft, avgLatency, avgJudgeScore, categoryStats, results,
                now.format(TIME_FMT)
        );
    }

    private List<EvalCategoryStat> buildCategoryStats(List<EvalCaseResult> results) {
        Map<String, List<EvalCaseResult>> grouped = new LinkedHashMap<>();
        for (EvalCaseResult r : results) {
            grouped.computeIfAbsent(r.category(), k -> new ArrayList<>()).add(r);
        }
        List<EvalCategoryStat> stats = new ArrayList<>();
        for (List<EvalCaseResult> list : grouped.values()) {
            EvalCaseResult first = list.getFirst();
            int total = list.size();
            int passed = (int) list.stream().filter(EvalCaseResult::passed).count();
            stats.add(new EvalCategoryStat(first.category(), first.categoryLabel(), total, passed, pct(passed, total)));
        }
        return stats;
    }

    private EvalRunSummary toSummary(EvalRun entity) {
        List<String> categories = readJson(entity.getCategoriesJson(), new TypeReference<>() {
        }, List.of());
        List<EvalCaseResult> results = readJson(entity.getResultsJson(), new TypeReference<>() {
        }, List.of());
        return new EvalRunSummary(
                entity.getRunId(),
                entity.getModelName(),
                categories,
                entity.isLlmJudgeEnabled(),
                entity.getTotalCases(),
                entity.getPassedCases(),
                entity.getPassRate(),
                entity.getRiskInterceptRate(),
                entity.getToolAccuracyRate(),
                entity.getCitationRate(),
                entity.getAvgTtftMs(),
                entity.getAvgLatencyMs(),
                entity.getAvgJudgeScore(),
                buildCategoryStats(results),
                results,
                entity.getCreatedAt().format(TIME_FMT)
        );
    }

    private double pct(int numerator, int denominator) {
        if (denominator == 0) {
            return 0.0;
        }
        return Math.round((numerator * 1000.0) / denominator) / 10.0;
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ex) {
            return "[]";
        }
    }

    private <T> T readJson(String json, TypeReference<T> ref, T fallback) {
        if (json == null || json.isBlank()) {
            return fallback;
        }
        try {
            return objectMapper.readValue(json, ref);
        } catch (Exception ex) {
            return fallback;
        }
    }

    private void sendEvent(SseEmitter emitter, String eventName, Object payload) {
        try {
            String json = objectMapper.writeValueAsString(payload);
            synchronized (emitter) {
                emitter.send(SseEmitter.event()
                        .name(eventName)
                        .data(json, MediaType.TEXT_PLAIN));
            }
        } catch (IOException ex) {
            log.debug("SSE eval client disconnected while sending {}: {}", eventName, ex.getMessage());
        }
    }
}
