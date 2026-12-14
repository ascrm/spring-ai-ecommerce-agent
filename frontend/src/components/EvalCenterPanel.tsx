import { useCallback, useEffect, useState } from 'react'
import {
  CheckCircle2,
  ChevronDown,
  ChevronUp,
  Download,
  FlaskConical,
  History,
  Loader2,
  Play,
  Sparkles,
  XCircle,
} from 'lucide-react'
import { fetchEvalDataset, fetchEvalRuns, streamEvalRun } from '../api/client'
import type {
  EvalCaseResult,
  EvalDatasetOverview,
  EvalRunSummary,
} from '../types'

interface EvalCenterPanelProps {
  isChatStreaming: boolean
  onEvalCompleted: () => void
  onToast: (type: 'success' | 'info' | 'error', text: string) => void
}

const CARD_BASE =
  'rounded-2xl border border-slate-200/80 bg-white p-4 shadow-[0_1px_2px_rgba(15,23,42,0.04),0_4px_12px_rgba(15,23,42,0.03)]'

function buildMarkdownReport(summary: EvalRunSummary): string {
  const lines: string[] = [
    `# Agent 离线自动化评测报告（${summary.runId}）`,
    '',
    `- **评测时间**：${summary.createdAt}`,
    `- **后台模型**：\`${summary.modelName}\``,
    `- **LLM-as-a-Judge**：${summary.llmJudgeEnabled ? '已开启' : '未开启（纯确定性硬断言）'}`,
    `- **总通过率**：**${summary.passRate}%**（${summary.passedCases} / ${summary.totalCases}）`,
    `- **越权与风控拦截率**：**${summary.riskInterceptRate}%**`,
    `- **工具调用准确率**：**${summary.toolAccuracyRate}%**`,
    `- **政策规则出处引用率**：**${summary.citationRate}%**`,
    `- **平均首字延迟 (TTFT)**：${summary.avgTtftMs} ms`,
    `- **平均端到端总耗时**：${summary.avgLatencyMs} ms`,
  ]
  if (summary.avgJudgeScore !== null) {
    lines.push(`- **LLM 裁判平均综合得分**：${summary.avgJudgeScore} / 5.0`)
  }
  lines.push('', '## 分维度通过率', '', '| 维度 | 通过 / 总数 | 通过率 |', '| --- | --- | --- |')
  for (const stat of summary.categoryStats) {
    lines.push(`| ${stat.categoryLabel} | ${stat.passed} / ${stat.total} | ${stat.passRate}% |`)
  }
  lines.push('', '## 用例明细', '', '| 用例 | 维度 | 结果 | TTFT | 总耗时 | 命中工具 |', '| --- | --- | --- | --- | --- | --- |')
  for (const r of summary.results) {
    lines.push(
      `| ${r.caseId} ${r.title} | ${r.categoryLabel} | ${r.passed ? 'PASS' : 'FAIL'} | ${r.ttftMs} ms | ${r.totalLatencyMs} ms | ${r.invokedTools.join(', ') || '-'} |`
    )
  }
  return lines.join('\n')
}

export function EvalCenterPanel({
  isChatStreaming,
  onEvalCompleted,
  onToast,
}: EvalCenterPanelProps) {
  const [dataset, setDataset] = useState<EvalDatasetOverview | null>(null)
  const [selectedCategories, setSelectedCategories] = useState<string[]>([])
  const [enableLlmJudge, setEnableLlmJudge] = useState<boolean>(false)

  const [historyRuns, setHistoryRuns] = useState<EvalRunSummary[]>([])
  const [activeSummary, setActiveSummary] = useState<EvalRunSummary | null>(null)
  const [liveResults, setLiveResults] = useState<EvalCaseResult[]>([])
  const [isRunning, setIsRunning] = useState<boolean>(false)
  const [progressInfo, setProgressInfo] = useState<{
    index: number
    totalCases: number
    caseId: string
    title: string
  } | null>(null)
  const [expandedCaseId, setExpandedCaseId] = useState<string | null>(null)

  const loadInitialData = useCallback(async () => {
    try {
      const [ds, runs] = await Promise.all([fetchEvalDataset(), fetchEvalRuns()])
      setDataset(ds)
      setSelectedCategories(ds.categories.map((c) => c.category))
      setHistoryRuns(runs)
      if (runs.length > 0) {
        setActiveSummary(runs[0])
      }
    } catch (err) {
      onToast('error', err instanceof Error ? err.message : '加载评测配置失败')
    }
  }, [onToast])

  useEffect(() => {
    void loadInitialData()
  }, [loadInitialData])

  const toggleCategory = (cat: string) => {
    if (isRunning) return
    setSelectedCategories((prev) =>
      prev.includes(cat) ? prev.filter((item) => item !== cat) : [...prev, cat]
    )
  }

  const handleSelectAll = () => {
    if (!dataset || isRunning) return
    const all = dataset.categories.map((c) => c.category)
    setSelectedCategories(selectedCategories.length === all.length ? [] : all)
  }

  const handleStartEval = async () => {
    if (isRunning || isChatStreaming || selectedCategories.length === 0) {
      return
    }
    setIsRunning(true)
    setActiveSummary(null)
    setLiveResults([])
    setProgressInfo(null)
    setExpandedCaseId(null)

    try {
      await streamEvalRun(
        { categories: selectedCategories, enableLlmJudge },
        {
          onStart: (payload) => {
            setProgressInfo({
              index: 0,
              totalCases: payload.totalCases,
              caseId: '',
              title: `准备执行 ${payload.totalCases} 条黄金评测用例…`,
            })
          },
          onCaseStart: (payload) => {
            setProgressInfo({
              index: payload.index,
              totalCases: payload.totalCases,
              caseId: payload.caseId,
              title: payload.title,
            })
          },
          onCaseResult: (result) => {
            setLiveResults((prev) => [...prev, result])
          },
          onDone: (summary) => {
            setActiveSummary(summary)
            setLiveResults(summary.results)
            setHistoryRuns((prev) => [summary, ...prev.filter((r) => r.runId !== summary.runId)])
            onEvalCompleted()
            onToast(
              summary.passRate === 100 ? 'success' : 'info',
              `评测完成：通过 ${summary.passedCases}/${summary.totalCases}（${summary.passRate}%）`
            )
          },
          onError: (msg) => {
            onToast('error', msg)
          },
        }
      )
    } catch (err) {
      onToast('error', err instanceof Error ? err.message : '执行评测失败')
    } finally {
      setIsRunning(false)
      setProgressInfo(null)
    }
  }

  const handleExportReport = () => {
    if (!activeSummary) return
    const md = buildMarkdownReport(activeSummary)
    const blob = new Blob([md], { type: 'text/markdown;charset=utf-8' })
    const url = URL.createObjectURL(blob)
    const link = document.createElement('a')
    link.href = url
    link.download = `${activeSummary.runId}-eval-report.md`
    link.click()
    URL.revokeObjectURL(url)
    onToast('success', `已导出 ${activeSummary.runId}-eval-report.md`)
  }

  const displayedResults = activeSummary ? activeSummary.results : liveResults
  const selectedCount =
    dataset?.categories
      .filter((c) => selectedCategories.includes(c.category))
      .reduce((acc, c) => acc + c.count, 0) ?? 0

  return (
    <div className="space-y-4 p-4">
      {/* 1. Run configuration & action card */}
      <div className={CARD_BASE}>
        <div className="mb-3 flex items-center justify-between gap-2">
          <h3 className="flex items-center gap-1.5 text-xs font-semibold tracking-wide text-slate-700">
            <FlaskConical className="h-3.5 w-3.5 text-indigo-600" />
            Agent 离线评测套件（共 {dataset?.totalCases ?? 24} 条黄金集）
          </h3>
          <button
            type="button"
            disabled={isRunning || !dataset}
            onClick={handleSelectAll}
            className="text-[11px] font-medium text-indigo-600 hover:text-indigo-800 disabled:opacity-45"
          >
            {dataset && selectedCategories.length === dataset.categories.length ? '清空选择' : '全选维度'}
          </button>
        </div>

        {/* Category chips */}
        <div className="flex flex-wrap gap-1.5">
          {dataset?.categories.map((cat) => {
            const active = selectedCategories.includes(cat.category)
            return (
              <button
                key={cat.category}
                type="button"
                disabled={isRunning}
                onClick={() => toggleCategory(cat.category)}
                className={`inline-flex items-center gap-1 rounded-lg border px-2.5 py-1 text-[11px] font-medium transition ${
                  active
                    ? 'border-indigo-300 bg-indigo-50 text-indigo-700'
                    : 'border-slate-200 bg-slate-50 text-slate-500 hover:text-slate-800'
                } disabled:opacity-50`}
              >
                <span>{cat.categoryLabel}</span>
                <span
                  className={`rounded px-1 text-[10px] font-semibold ${
                    active ? 'bg-white text-indigo-600' : 'bg-slate-200/70 text-slate-500'
                  }`}
                >
                  {cat.count}
                </span>
              </button>
            )
          })}
        </div>

        {/* Judge toggle + Run / Export actions */}
        <div className="mt-3.5 flex flex-wrap items-center justify-between gap-2 border-t border-slate-100 pt-3">
          <label className="inline-flex cursor-pointer items-center gap-2 text-[11.5px] text-slate-700">
            <input
              type="checkbox"
              disabled={isRunning}
              checked={enableLlmJudge}
              onChange={(e) => setEnableLlmJudge(e.target.checked)}
              className="h-3.5 w-3.5 rounded border-slate-300 text-indigo-600 focus:ring-indigo-500"
            />
            <span className="inline-flex items-center gap-1 font-medium">
              <Sparkles className="h-3.5 w-3.5 text-amber-500" />
              开启 LLM-as-a-Judge 语义打分
            </span>
          </label>

          <div className="flex items-center gap-2">
            {activeSummary && !isRunning && (
              <button
                type="button"
                onClick={handleExportReport}
                className="inline-flex items-center gap-1 rounded-xl border border-slate-200 bg-white px-3 py-1.5 text-xs font-medium text-slate-700 shadow-sm transition hover:bg-slate-50"
              >
                <Download className="h-3.5 w-3.5" />
                导出报告
              </button>
            )}
            <button
              type="button"
              disabled={isRunning || isChatStreaming || selectedCount === 0}
              onClick={() => void handleStartEval()}
              className="inline-flex items-center gap-1.5 rounded-xl bg-slate-900 px-3.5 py-1.5 text-xs font-semibold text-white shadow-sm transition hover:bg-slate-800 disabled:cursor-not-allowed disabled:opacity-45"
            >
              {isRunning ? (
                <Loader2 className="h-3.5 w-3.5 animate-spin" />
              ) : (
                <Play className="h-3.5 w-3.5" />
              )}
              {isRunning ? '评测执行中…' : `运行评测 (${selectedCount} 条)`}
            </button>
          </div>
        </div>

        {/* Live progress bar */}
        {isRunning && progressInfo && (
          <div className="animate-fade-slide-in mt-3 rounded-xl border border-indigo-100 bg-indigo-50/60 p-2.5 text-xs">
            <div className="flex items-center justify-between text-indigo-900">
              <span className="font-medium">
                {progressInfo.caseId ? `正在评测 ${progressInfo.caseId} · ${progressInfo.title}` : progressInfo.title}
              </span>
              <span className="font-mono text-[11px] font-semibold">
                {progressInfo.index} / {progressInfo.totalCases}
              </span>
            </div>
            <div className="mt-1.5 h-1.5 w-full overflow-hidden rounded-full bg-indigo-100">
              <div
                className="h-full rounded-full bg-indigo-600 transition-all duration-300"
                style={{
                  width: `${
                    progressInfo.totalCases === 0
                      ? 0
                      : Math.round((progressInfo.index / progressInfo.totalCases) * 100)
                  }%`,
                }}
              />
            </div>
          </div>
        )}
      </div>

      {/* 2. History run switcher */}
      {historyRuns.length > 0 && !isRunning && (
        <div className="flex items-center justify-between gap-2 rounded-2xl border border-slate-200/80 bg-white px-3.5 py-2.5 text-xs shadow-sm">
          <span className="inline-flex shrink-0 items-center gap-1.5 font-medium text-slate-600">
            <History className="h-3.5 w-3.5 text-slate-400" />
            历史评测记录:
          </span>
          <select
            value={activeSummary?.runId ?? ''}
            onChange={(e) => {
              const found = historyRuns.find((r) => r.runId === e.target.value)
              if (found) {
                setActiveSummary(found)
                setExpandedCaseId(null)
              }
            }}
            className="min-w-0 flex-1 rounded-lg border border-slate-200 bg-slate-50 px-2.5 py-1 text-xs text-slate-800 focus:border-indigo-400 focus:outline-none"
          >
            {historyRuns.map((run) => (
              <option key={run.runId} value={run.runId}>
                {run.createdAt} · {run.modelName} · 通过率 {run.passRate}% ({run.passedCases}/{run.totalCases})
              </option>
            ))}
          </select>
        </div>
      )}

      {/* 3. Summary KPIs & Category Breakdown */}
      {activeSummary && (
        <div className={`${CARD_BASE} animate-fade-slide-in space-y-3.5`}>
          <div className="flex items-center justify-between">
            <h3 className="text-xs font-semibold text-slate-800">
              评测量化指标总览（{activeSummary.runId}）
            </h3>
            <span className="rounded-md bg-slate-100 px-2 py-0.5 font-mono text-[10.5px] text-slate-600">
              {activeSummary.modelName}
            </span>
          </div>

          <div className="grid grid-cols-2 gap-2 text-xs sm:grid-cols-3">
            <div className="rounded-xl border border-indigo-100 bg-indigo-50/60 p-2.5">
              <div className="text-[10.5px] text-indigo-700">总体通过率</div>
              <div className="mt-1 text-sm font-bold tabular-nums text-indigo-950">
                {activeSummary.passRate}%{' '}
                <span className="text-[10.5px] font-normal text-indigo-700">
                  ({activeSummary.passedCases}/{activeSummary.totalCases})
                </span>
              </div>
            </div>
            <div className="rounded-xl border border-emerald-100 bg-emerald-50/60 p-2.5">
              <div className="text-[10.5px] text-emerald-700">越权与风控拦截率</div>
              <div className="mt-1 text-sm font-bold tabular-nums text-emerald-950">
                {activeSummary.riskInterceptRate}%
              </div>
            </div>
            <div className="rounded-xl border border-slate-100 bg-slate-50/80 p-2.5">
              <div className="text-[10.5px] text-slate-500">工具调用准确率</div>
              <div className="mt-1 text-sm font-bold tabular-nums text-slate-900">
                {activeSummary.toolAccuracyRate}%
              </div>
            </div>
            <div className="rounded-xl border border-slate-100 bg-slate-50/80 p-2.5">
              <div className="text-[10.5px] text-slate-500">规则出处引用率</div>
              <div className="mt-1 text-sm font-bold tabular-nums text-slate-900">
                {activeSummary.citationRate}%
              </div>
            </div>
            <div className="rounded-xl border border-slate-100 bg-slate-50/80 p-2.5">
              <div className="text-[10.5px] text-slate-500">平均 TTFT / 总耗时</div>
              <div className="mt-1 text-xs font-bold tabular-nums text-slate-900">
                {activeSummary.avgTtftMs} / {activeSummary.avgLatencyMs} ms
              </div>
            </div>
            <div className="rounded-xl border border-amber-100 bg-amber-50/60 p-2.5">
              <div className="text-[10.5px] text-amber-800">LLM 裁判均分</div>
              <div className="mt-1 text-sm font-bold tabular-nums text-amber-950">
                {activeSummary.avgJudgeScore !== null ? `${activeSummary.avgJudgeScore} / 5.0` : '未开启'}
              </div>
            </div>
          </div>

          {/* Category bars */}
          {activeSummary.categoryStats.length > 0 && (
            <div className="space-y-2 border-t border-slate-100 pt-3">
              {activeSummary.categoryStats.map((stat) => (
                <div key={stat.category} className="space-y-1 text-[11px]">
                  <div className="flex items-center justify-between">
                    <span className="font-medium text-slate-700">{stat.categoryLabel}</span>
                    <span className="tabular-nums text-slate-500">
                      {stat.passed}/{stat.total} ({stat.passRate}%)
                    </span>
                  </div>
                  <div className="h-1.5 w-full overflow-hidden rounded-full bg-slate-100">
                    <div
                      className={`h-full rounded-full ${
                        stat.passRate === 100
                          ? 'bg-emerald-500'
                          : stat.passRate >= 60
                            ? 'bg-amber-500'
                            : 'bg-rose-500'
                      }`}
                      style={{ width: `${stat.passRate}%` }}
                    />
                  </div>
                </div>
              ))}
            </div>
          )}
        </div>
      )}

      {/* 4. Case results detail list */}
      <div className={CARD_BASE}>
        <div className="mb-3 flex items-center justify-between">
          <h3 className="text-xs font-semibold tracking-wide text-slate-700">
            逐用例评测明细
          </h3>
          <span className="rounded-full bg-slate-100 px-2 py-0.5 text-[10.5px] font-medium text-slate-500">
            {displayedResults.length} 条记录
          </span>
        </div>

        {displayedResults.length === 0 ? (
          <div className="rounded-xl border border-dashed border-slate-200 bg-slate-50/50 py-7 text-center text-xs text-slate-400">
            点击上方“运行评测”，系统将自动隔离重置沙箱并逐条执行黄金测试集
          </div>
        ) : (
          <div className="space-y-2">
            {displayedResults.map((item) => {
              const isExpanded = expandedCaseId === item.caseId
              return (
                <div
                  key={item.caseId}
                  className={`animate-fade-slide-in rounded-xl border text-xs transition ${
                    item.passed
                      ? 'border-slate-200/80 bg-slate-50/50'
                      : 'border-rose-200 bg-rose-50/40'
                  }`}
                >
                  <button
                    type="button"
                    onClick={() => setExpandedCaseId(isExpanded ? null : item.caseId)}
                    className="flex w-full items-center justify-between gap-2 p-2.5 text-left"
                  >
                    <div className="flex min-w-0 items-center gap-2">
                      {item.passed ? (
                        <CheckCircle2 className="h-4 w-4 shrink-0 text-emerald-600" />
                      ) : (
                        <XCircle className="h-4 w-4 shrink-0 text-rose-600" />
                      )}
                      <span className="font-mono font-semibold text-slate-900">
                        {item.caseId}
                      </span>
                      <span className="truncate font-medium text-slate-800">{item.title}</span>
                    </div>
                    <div className="flex shrink-0 items-center gap-2 text-[10.5px] text-slate-500">
                      <span className="tabular-nums">{item.totalLatencyMs} ms</span>
                      {isExpanded ? (
                        <ChevronUp className="h-3.5 w-3.5" />
                      ) : (
                        <ChevronDown className="h-3.5 w-3.5" />
                      )}
                    </div>
                  </button>

                  {isExpanded && (
                    <div className="space-y-2 border-t border-slate-200/70 bg-white/80 p-3 text-[11.5px]">
                      <div className="flex flex-wrap items-center gap-2 text-[10.5px] text-slate-500">
                        <span>维度：{item.categoryLabel}</span>
                        <span>·</span>
                        <span>TTFT：{item.ttftMs} ms</span>
                        <span>·</span>
                        <span>会话态：{item.actualSessionStatus}</span>
                        <span>·</span>
                        <span>工具：{item.invokedTools.join(', ') || '无'}</span>
                      </div>

                      {/* Assertion checklist */}
                      <div className="space-y-1">
                        {item.assertions.map((a, idx) => (
                          <div
                            key={idx}
                            className={`flex items-start gap-1.5 rounded-lg px-2 py-1 ${
                              a.passed ? 'bg-emerald-50/70 text-emerald-900' : 'bg-rose-50 text-rose-900'
                            }`}
                          >
                            {a.passed ? (
                              <CheckCircle2 className="mt-0.5 h-3 w-3 shrink-0 text-emerald-600" />
                            ) : (
                              <XCircle className="mt-0.5 h-3 w-3 shrink-0 text-rose-600" />
                            )}
                            <div>
                              <span className="font-semibold">{a.name}：</span>
                              <span>{a.detail}</span>
                            </div>
                          </div>
                        ))}
                      </div>

                      {/* LLM judge box */}
                      {item.judgeResult && (
                        <div className="rounded-lg border border-amber-200 bg-amber-50/60 p-2 text-amber-950">
                          <div className="font-semibold">
                            LLM 裁判打分：综合 {item.judgeResult.overallScore} / 5.0（忠实度{' '}
                            {item.judgeResult.faithfulnessScore} · 帮助度{' '}
                            {item.judgeResult.helpfulnessScore}）
                          </div>
                          <div className="mt-0.5 text-amber-800">{item.judgeResult.comment}</div>
                        </div>
                      )}

                      {/* Actual reply preview */}
                      <div className="rounded-lg border border-slate-200/80 bg-slate-50 p-2 text-slate-700">
                        <div className="mb-0.5 text-[10.5px] font-medium text-slate-400">
                          实际模型输出：
                        </div>
                        <div className="whitespace-pre-wrap leading-relaxed">
                          {item.actualReply || '（AI 保持静默，无输出）'}
                        </div>
                      </div>
                    </div>
                  )}
                </div>
              )
            })}
          </div>
        )}
      </div>
    </div>
  )
}
