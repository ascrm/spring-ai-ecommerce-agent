import {
  Activity,
  AlertTriangle,
  CheckCircle2,
  Clock,
  Copy,
  Headset,
  Info,
  ShieldAlert,
  Sparkles,
} from 'lucide-react'
import {
  SESSION_STATUS_META,
  type RiskDecision,
  type SessionStatus,
  type TurnTraceSnapshot,
} from '../types'

interface DecisionInsightPanelProps {
  trace: TurnTraceSnapshot | null
  sessionStatus: SessionStatus
  onTakeover: () => void
  onFillHumanDraft: (openingText: string) => void
}

const LIFECYCLE_STEPS: Array<{ status: SessionStatus; label: string }> = [
  { status: 'AI_HANDLING', label: 'AI 接待中' },
  { status: 'QUEUED_FOR_HUMAN', label: '排队待接入' },
  { status: 'HUMAN_HANDLING', label: '人工接管中' },
  { status: 'CLOSED', label: '服务已结束' },
]

const DECISION_STYLE: Record<
  RiskDecision,
  { label: string; badge: string; dot: string; ring: string; icon: typeof CheckCircle2 }
> = {
  PASS: {
    label: '校验通过',
    badge: 'bg-emerald-50 text-emerald-700 border-emerald-200',
    dot: 'bg-emerald-500 text-white',
    ring: 'ring-emerald-100',
    icon: CheckCircle2,
  },
  BLOCKED: {
    label: '规则拦截',
    badge: 'bg-rose-50 text-rose-700 border-rose-200',
    dot: 'bg-rose-500 text-white',
    ring: 'ring-rose-100',
    icon: ShieldAlert,
  },
  ESCALATED: {
    label: '风控挂起 / 转人工',
    badge: 'bg-amber-50 text-amber-700 border-amber-200',
    dot: 'bg-amber-500 text-white',
    ring: 'ring-amber-100',
    icon: AlertTriangle,
  },
  INFO: {
    label: '状态提示',
    badge: 'bg-slate-100 text-slate-700 border-slate-200',
    dot: 'bg-slate-500 text-white',
    ring: 'ring-slate-100',
    icon: Info,
  },
}

const CARD_BASE =
  'rounded-2xl border border-slate-200/80 bg-white p-4 shadow-[0_1px_2px_rgba(15,23,42,0.04),0_4px_12px_rgba(15,23,42,0.03)]'

export function DecisionInsightPanel({
  trace,
  sessionStatus,
  onTakeover,
  onFillHumanDraft,
}: DecisionInsightPanelProps) {
  const statusMeta = SESSION_STATUS_META[sessionStatus]
  const activeStepIdx = LIFECYCLE_STEPS.findIndex((s) => s.status === sessionStatus)
  const slots = trace?.extractedSlots ? Object.entries(trace.extractedSlots) : []
  const steps = trace?.steps ?? []
  const summary = trace?.handoffSummary
  const metrics = trace?.metrics

  return (
    <div className="space-y-4 p-4">
      {/* 1. 4-State Lifecycle Stepper + Intent & Slots */}
      <div className={CARD_BASE}>
        <div className="mb-3 flex items-center justify-between">
          <h3 className="flex items-center gap-1.5 text-xs font-semibold tracking-wide text-slate-700">
            <Activity className="h-3.5 w-3.5 text-indigo-600" />
            会话生命周期与意图识别
          </h3>
          <span
            className={`inline-flex items-center gap-1.5 rounded-full border px-2.5 py-0.5 text-[11px] font-medium ${statusMeta.badgeClass}`}
          >
            <span className={`h-1.5 w-1.5 rounded-full ${statusMeta.dotClass}`} />
            {statusMeta.label}
          </span>
        </div>

        {/* 4-state horizontal stepper */}
        <div className="mb-3.5 rounded-xl border border-slate-100 bg-slate-50/80 px-3 py-2.5">
          <div className="grid grid-cols-4 gap-1.5">
            {LIFECYCLE_STEPS.map((step, idx) => {
              const isCurrent = idx === activeStepIdx
              const isPassed = idx < activeStepIdx
              return (
                <div key={step.status} className="flex flex-col items-center text-center">
                  <div className="flex w-full items-center">
                    <div
                      className={`h-0.5 flex-1 rounded-full ${
                        idx === 0
                          ? 'bg-transparent'
                          : isPassed || isCurrent
                            ? 'bg-indigo-400'
                            : 'bg-slate-200'
                      }`}
                    />
                    <span
                      className={`flex h-5 w-5 shrink-0 items-center justify-center rounded-full text-[10px] font-bold transition ${
                        isCurrent
                          ? 'bg-indigo-600 text-white ring-4 ring-indigo-100'
                          : isPassed
                            ? 'bg-indigo-100 text-indigo-700'
                            : 'bg-slate-200 text-slate-500'
                      }`}
                    >
                      {idx + 1}
                    </span>
                    <div
                      className={`h-0.5 flex-1 rounded-full ${
                        idx === LIFECYCLE_STEPS.length - 1
                          ? 'bg-transparent'
                          : isPassed
                            ? 'bg-indigo-400'
                            : 'bg-slate-200'
                      }`}
                    />
                  </div>
                  <span
                    className={`mt-1 text-[10.5px] font-medium ${
                      isCurrent
                        ? 'text-indigo-700'
                        : isPassed
                          ? 'text-slate-600'
                          : 'text-slate-400'
                    }`}
                  >
                    {step.label}
                  </span>
                </div>
              )
            })}
          </div>
        </div>

        <div className="space-y-2 text-xs">
          <div className="flex items-center justify-between rounded-xl border border-slate-100 bg-slate-50/70 px-3 py-2">
            <span className="text-slate-500">本轮业务意图</span>
            <span className="rounded-md bg-white px-2 py-0.5 font-semibold text-slate-900 ring-1 ring-slate-200/80">
              {trace?.intent || '待机就绪'}
            </span>
          </div>

          <div className="rounded-xl border border-slate-100 bg-slate-50/70 px-3 py-2.5">
            <div className="mb-1.5 text-[11px] font-medium text-slate-500">抽取关键槽位参数</div>
            {slots.length === 0 ? (
              <span className="text-[11px] text-slate-400">暂无抽取参数</span>
            ) : (
              <div className="flex flex-wrap gap-1.5">
                {slots.map(([key, value]) => (
                  <span
                    key={key}
                    className="inline-flex items-center gap-1 rounded-lg border border-indigo-200/70 bg-white px-2 py-0.5 text-[11px] text-slate-700 shadow-sm"
                  >
                    <span className="font-mono font-semibold text-indigo-600">{key}</span>
                    <span className="text-slate-300">/</span>
                    <span>{value}</span>
                  </span>
                ))}
              </div>
            )}
          </div>
        </div>
      </div>

      {/* 2. Structured Handoff Summary Card */}
      {summary && (
        <div className="animate-fade-slide-in rounded-2xl border border-amber-200/90 border-l-4 border-l-amber-500 bg-gradient-to-br from-amber-50/90 via-white to-orange-50/40 p-4 shadow-[0_2px_8px_rgba(245,158,11,0.08)]">
          <div className="mb-3 flex items-center justify-between">
            <h3 className="flex items-center gap-1.5 text-xs font-semibold text-amber-950">
              <Sparkles className="h-3.5 w-3.5 text-amber-600" />
              一页式人工交接摘要卡片
            </h3>
            {sessionStatus === 'QUEUED_FOR_HUMAN' && (
              <button
                type="button"
                onClick={onTakeover}
                className="inline-flex items-center gap-1 rounded-lg bg-amber-600 px-2.5 py-1 text-[11px] font-medium text-white shadow-sm transition hover:bg-amber-700"
              >
                <Headset className="h-3 w-3" />
                立即接入会话
              </button>
            )}
          </div>

          <div className="space-y-2 text-xs text-slate-700">
            <div className="grid grid-cols-2 gap-2">
              <div className="rounded-xl border border-amber-100 bg-white/90 p-2.5">
                <div className="text-[10.5px] text-slate-400">消费者账号</div>
                <div className="mt-0.5 font-medium text-slate-900">{summary.customerAccount}</div>
              </div>
              <div className="rounded-xl border border-amber-100 bg-white/90 p-2.5">
                <div className="text-[10.5px] text-slate-400">关联订单号</div>
                <div className="mt-0.5 font-mono font-semibold text-slate-900">
                  {summary.orderNo}
                </div>
              </div>
            </div>

            <div className="rounded-xl border border-amber-100 bg-white/90 p-2.5">
              <div className="text-[10.5px] text-slate-400">核心诉求摘要</div>
              <div className="mt-0.5 font-medium text-slate-900">{summary.coreAppeal}</div>
            </div>

            <div className="rounded-xl border border-amber-100 bg-white/90 p-2.5">
              <div className="text-[10.5px] text-slate-400">系统已执行查询与风控动作</div>
              <ul className="mt-1 list-disc space-y-0.5 pl-4 text-[11.5px] text-slate-700">
                {summary.executedActions.map((act, idx) => (
                  <li key={idx}>{act}</li>
                ))}
              </ul>
            </div>

            <div className="flex items-center justify-between rounded-xl border border-amber-100 bg-white/90 px-2.5 py-2">
              <span className="text-[11px] text-slate-400">用户情绪判断</span>
              <span className="rounded-md bg-amber-100/80 px-2 py-0.5 text-[11px] font-semibold text-amber-900">
                {summary.userEmotion}
              </span>
            </div>

            <div className="rounded-xl border border-amber-200/80 bg-white p-2.5">
              <div className="mb-1 flex items-center justify-between">
                <span className="text-[11px] font-semibold text-amber-800">
                  推荐首句安抚话术
                </span>
                <button
                  type="button"
                  onClick={() => onFillHumanDraft(summary.recommendedOpening)}
                  className="inline-flex items-center gap-1 rounded-md bg-indigo-50 px-2 py-0.5 text-[11px] font-medium text-indigo-700 transition hover:bg-indigo-100"
                >
                  <Copy className="h-3 w-3" />
                  填入回复框
                </button>
              </div>
              <p className="text-[11.5px] leading-relaxed text-slate-700">
                {summary.recommendedOpening}
              </p>
            </div>
          </div>
        </div>
      )}

      {/* 3. Connected Vertical Action & Risk Audit Timeline */}
      <div className={CARD_BASE}>
        <div className="mb-3 flex items-center justify-between">
          <h3 className="text-xs font-semibold tracking-wide text-slate-700">
            业务动作与风控追踪轴
          </h3>
          {steps.length > 0 && (
            <span className="rounded-full bg-slate-100 px-2 py-0.5 text-[10.5px] font-medium text-slate-500">
              {steps.length} 个审计节点
            </span>
          )}
        </div>

        {steps.length === 0 ? (
          <div className="rounded-xl border border-dashed border-slate-200 bg-slate-50/50 py-7 text-center text-xs text-slate-400">
            点击上方测试胶囊或发送对话后，此处将实时展开 Tool Calling 与硬性风控审计链路
          </div>
        ) : (
          <div className="relative space-y-3 pl-5 before:absolute before:bottom-2 before:left-[9px] before:top-2 before:w-0.5 before:bg-slate-200">
            {steps.map((step, idx) => {
              const style = DECISION_STYLE[step.decision] ?? DECISION_STYLE.INFO
              const Icon = style.icon
              return (
                <div
                  key={`${step.toolName}-${idx}`}
                  className="animate-fade-slide-in relative rounded-xl border border-slate-200/80 bg-slate-50/60 p-3 transition hover:bg-white hover:shadow-sm"
                >
                  <span
                    className={`absolute -left-[22px] top-3.5 flex h-4 w-4 items-center justify-center rounded-full ring-4 ${style.dot} ${style.ring}`}
                  >
                    <Icon className="h-2.5 w-2.5" />
                  </span>

                  <div className="flex items-center justify-between gap-2">
                    <span className="text-xs font-semibold text-slate-900">{step.stepName}</span>
                    <span
                      className={`rounded-md border px-1.5 py-0.5 text-[10px] font-semibold ${style.badge}`}
                    >
                      {style.label}
                    </span>
                  </div>
                  <p className="mt-1.5 text-[11.5px] leading-relaxed text-slate-600">
                    {step.detail}
                  </p>
                  <div className="mt-2 flex items-center justify-between text-[10.5px] text-slate-400">
                    <span className="rounded bg-white px-1.5 py-0.5 font-mono text-slate-500 ring-1 ring-slate-200/80">
                      {step.toolName}
                    </span>
                    <span className="tabular-nums">{step.timestamp}</span>
                  </div>
                </div>
              )
            })}
          </div>
        )}
      </div>

      {/* 4. Service Efficiency & Risk KPI Grid */}
      <div className={CARD_BASE}>
        <h3 className="mb-3 flex items-center gap-1.5 text-xs font-semibold tracking-wide text-slate-700">
          <Clock className="h-3.5 w-3.5 text-slate-400" />
          服务效率与风控统计
        </h3>
        <div className="grid grid-cols-2 gap-2.5 text-xs sm:grid-cols-3">
          <div className="rounded-xl border border-slate-100 bg-slate-50/80 p-2.5">
            <div className="text-[10.5px] text-slate-400">本轮耗时</div>
            <div className="mt-1 text-sm font-bold tabular-nums text-slate-900">
              {trace?.latencyMs ?? 0} <span className="text-[11px] font-normal text-slate-500">ms</span>
            </div>
          </div>
          <div className="rounded-xl border border-slate-100 bg-slate-50/80 p-2.5">
            <div className="text-[10.5px] text-slate-400">平均响应</div>
            <div className="mt-1 text-sm font-bold tabular-nums text-slate-900">
              {metrics?.avgLatencyMs ?? 0}{' '}
              <span className="text-[11px] font-normal text-slate-500">ms</span>
            </div>
          </div>
          <div className="rounded-xl border border-slate-100 bg-slate-50/80 p-2.5">
            <div className="text-[10.5px] text-slate-400">累计 AI 轮次</div>
            <div className="mt-1 text-sm font-bold tabular-nums text-slate-900">
              {metrics?.totalAiTurns ?? 0}{' '}
              <span className="text-[11px] font-normal text-slate-500">轮</span>
            </div>
          </div>
          <div className="rounded-xl border border-emerald-100 bg-emerald-50/60 p-2.5">
            <div className="text-[10.5px] text-emerald-700">自动极速退款</div>
            <div className="mt-1 text-sm font-bold tabular-nums text-emerald-900">
              {metrics?.autoApprovedTickets ?? 0}{' '}
              <span className="text-[11px] font-normal text-emerald-700">单</span>
            </div>
          </div>
          <div className="rounded-xl border border-amber-100 bg-amber-50/60 p-2.5">
            <div className="text-[10.5px] text-amber-700">待人工审核</div>
            <div className="mt-1 text-sm font-bold tabular-nums text-amber-900">
              {metrics?.pendingReviewTickets ?? 0}{' '}
              <span className="text-[11px] font-normal text-amber-700">单</span>
            </div>
          </div>
          <div className="rounded-xl border border-rose-100 bg-rose-50/60 p-2.5">
            <div className="text-[10.5px] text-rose-700">累计风控拦截</div>
            <div className="mt-1 text-sm font-bold tabular-nums text-rose-900">
              {metrics?.blockedRiskCount ?? 0}{' '}
              <span className="text-[11px] font-normal text-rose-700">次</span>
            </div>
          </div>
        </div>
      </div>
    </div>
  )
}
