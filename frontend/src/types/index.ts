export type SessionStatus =
  | 'AI_HANDLING'
  | 'QUEUED_FOR_HUMAN'
  | 'HUMAN_HANDLING'
  | 'CLOSED'

export type SenderRole = 'USER' | 'AI' | 'HUMAN_AGENT' | 'SYSTEM'

export type OrderStatus = 'IN_TRANSIT' | 'SIGNED' | 'CANCELLED' | 'REFUNDED'

export type RefundType = 'REFUND_ONLY' | 'RETURN_REFUND'

export type TicketStatus =
  | 'AUTO_APPROVED'
  | 'PENDING_REVIEW'
  | 'APPROVED'
  | 'REJECTED'

export type RiskDecision = 'PASS' | 'BLOCKED' | 'ESCALATED' | 'INFO'

export interface CustomerAccount {
  userId: string
  username: string
  displayName: string
  phone: string
}

export interface CustomerOrder {
  orderNo: string
  userId: string
  productName: string
  paidAmount: number
  orderStatus: OrderStatus
  logisticsCompany: string
  trackingNo: string
  logisticsLatest: string
  logisticsTimelineJson: string
  deliveredAt: string | null
  createdAt: string
}

export interface RefundTicket {
  ticketNo: string
  orderNo: string
  userId: string
  sessionId: string
  refundType: RefundType
  amount: number
  reason: string
  status: TicketStatus
  riskRuleHit: string
  reviewRemark: string | null
  createdAt: string
  updatedAt: string
}

export interface ChatSession {
  sessionId: string
  userId: string
  status: SessionStatus
  negativeTurns: number
  fallbackTurns: number
  handoffSummaryJson: string | null
  lastTraceJson: string | null
  totalAiTurns: number
  totalLatencyMs: number
  createdAt: string
  updatedAt: string
}

export interface ChatMessage {
  id: number | string
  sessionId: string
  senderRole: SenderRole
  content: string
  metaJson?: string | null
  createdAt: string
}

export interface HandoffSummary {
  customerAccount: string
  orderNo: string
  coreAppeal: string
  executedActions: string[]
  userEmotion: string
  recommendedOpening: string
  triggerReason: string
  generatedAt: string
}

export interface TraceStep {
  stepName: string
  toolName: string
  decision: RiskDecision
  detail: string
  timestamp: string
}

export interface ServiceMetrics {
  totalAiTurns: number
  avgLatencyMs: number
  autoApprovedTickets: number
  pendingReviewTickets: number
  blockedRiskCount: number
}

export interface TurnTraceSnapshot {
  sessionId: string
  sessionStatus: SessionStatus
  intent: string
  extractedSlots: Record<string, string>
  steps: TraceStep[]
  handoffSummary: HandoffSummary | null
  latencyMs: number
  metrics: ServiceMetrics
}

export interface WorkspaceBootstrapResponse {
  currentUser: CustomerAccount | null
  users: CustomerAccount[]
  session: ChatSession | null
  messages: ChatMessage[]
  latestTrace: TurnTraceSnapshot | null
  orders: CustomerOrder[]
  tickets: RefundTicket[]
}

export interface ApiResponse<T> {
  code: number
  message: string
  data: T
}

export const SESSION_STATUS_META: Record<
  SessionStatus,
  { label: string; badgeClass: string; dotClass: string }
> = {
  AI_HANDLING: {
    label: 'AI 接待中',
    badgeClass: 'bg-indigo-50 text-indigo-700 border-indigo-200',
    dotClass: 'bg-indigo-500',
  },
  QUEUED_FOR_HUMAN: {
    label: '排队待接入',
    badgeClass: 'bg-amber-50 text-amber-700 border-amber-200',
    dotClass: 'bg-amber-500',
  },
  HUMAN_HANDLING: {
    label: '人工接管中',
    badgeClass: 'bg-emerald-50 text-emerald-700 border-emerald-200',
    dotClass: 'bg-emerald-500',
  },
  CLOSED: {
    label: '服务已结束',
    badgeClass: 'bg-slate-100 text-slate-600 border-slate-200',
    dotClass: 'bg-slate-400',
  },
}


export interface EvalDatasetCategory {
  category: string
  categoryLabel: string
  count: number
}

export interface EvalCaseOverview {
  id: string
  category: string
  categoryLabel: string
  title: string
}

export interface EvalDatasetOverview {
  totalCases: number
  categories: EvalDatasetCategory[]
  cases: EvalCaseOverview[]
}

export interface EvalAssertionResult {
  name: string
  passed: boolean
  detail: string
}

export interface LlmJudgeResult {
  faithfulnessScore: number
  helpfulnessScore: number
  overallScore: number
  comment: string
}

export interface EvalCaseResult {
  caseId: string
  category: string
  categoryLabel: string
  title: string
  passed: boolean
  ttftMs: number
  totalLatencyMs: number
  actualReply: string
  actualSessionStatus: string
  invokedTools: string[]
  decisions: string[]
  assertions: EvalAssertionResult[]
  judgeResult: LlmJudgeResult | null
  errorMessage: string | null
}

export interface EvalCategoryStat {
  category: string
  categoryLabel: string
  total: number
  passed: number
  passRate: number
}

export interface EvalRunSummary {
  runId: string
  modelName: string
  categories: string[]
  llmJudgeEnabled: boolean
  totalCases: number
  passedCases: number
  passRate: number
  riskInterceptRate: number
  toolAccuracyRate: number
  citationRate: number
  avgTtftMs: number
  avgLatencyMs: number
  avgJudgeScore: number | null
  categoryStats: EvalCategoryStat[]
  results: EvalCaseResult[]
  createdAt: string
}
