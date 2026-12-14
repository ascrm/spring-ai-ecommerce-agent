import { RotateCcw, ShieldCheck, UserCheck } from 'lucide-react'
import { SESSION_STATUS_META, type CustomerAccount, type SessionStatus } from '../types'

interface TopControlBarProps {
  users: CustomerAccount[]
  currentUserId: string
  sessionStatus: SessionStatus
  isStreaming: boolean
  isResetting: boolean
  onSwitchUser: (userId: string) => void
  onResetSandbox: () => void
}

export function TopControlBar({
  users,
  currentUserId,
  sessionStatus,
  isStreaming,
  isResetting,
  onSwitchUser,
  onResetSandbox,
}: TopControlBarProps) {
  const statusMeta = SESSION_STATUS_META[sessionStatus]
  const isPulseActive = sessionStatus !== 'CLOSED'

  return (
    <header className="z-20 flex flex-wrap items-center justify-between gap-3 border-b border-slate-200/80 bg-white/95 px-5 py-3 backdrop-blur-md">
      <div className="flex items-center gap-3">
        <div className="flex h-9 w-9 items-center justify-center rounded-xl bg-gradient-to-br from-slate-900 via-slate-800 to-indigo-900 text-white shadow-sm shadow-indigo-950/15">
          <ShieldCheck className="h-5 w-5" />
        </div>
        <div>
          <div className="flex items-center gap-2">
            <h1 className="text-sm font-semibold tracking-tight text-slate-900">
              智盾优选 · 业务闭环智能客服工作台
            </h1>
            <span className="hidden rounded-md bg-indigo-50 px-1.5 py-0.5 text-[10px] font-semibold text-indigo-700 ring-1 ring-indigo-200/70 sm:inline-block">
              Agent Workbench
            </span>
          </div>
          <p className="text-[11px] text-slate-500">
            Spring AI 1.1 · Qdrant RAG · 资金与越权风控 · 人机协同状态机
          </p>
        </div>
      </div>

      <div className="flex flex-wrap items-center gap-2.5">
        {/* Simulated consumer segmented switcher */}
        <div className="flex items-center gap-1 rounded-xl border border-slate-200/90 bg-slate-100/80 p-1">
          <span className="flex items-center gap-1 px-2 text-[11px] font-medium text-slate-500">
            <UserCheck className="h-3.5 w-3.5 text-slate-400" />
            模拟登录
          </span>
          {users.map((user) => {
            const active = user.userId === currentUserId
            const shortCode = user.userId === 'user_a' ? 'A' : 'B'
            return (
              <button
                key={user.userId}
                type="button"
                disabled={isStreaming}
                onClick={() => onSwitchUser(user.userId)}
                className={`inline-flex items-center gap-1.5 rounded-lg px-2.5 py-1 text-xs font-medium transition-all ${
                  active
                    ? 'bg-white text-slate-900 shadow-sm ring-1 ring-slate-200/80'
                    : 'text-slate-600 hover:text-slate-900'
                } disabled:cursor-not-allowed disabled:opacity-50`}
              >
                <span
                  className={`flex h-4 w-4 items-center justify-center rounded-full text-[10px] font-bold ${
                    active ? 'bg-indigo-600 text-white' : 'bg-slate-200 text-slate-600'
                  }`}
                >
                  {shortCode}
                </span>
                {user.displayName}
              </button>
            )
          })}
        </div>

        {/* 4-state live session badge */}
        <span
          className={`inline-flex items-center gap-1.5 rounded-full border px-3 py-1 text-xs font-medium shadow-sm ${statusMeta.badgeClass}`}
        >
          <span className="relative flex h-2 w-2">
            {isPulseActive && (
              <span
                className={`absolute inline-flex h-full w-full animate-ping rounded-full opacity-60 ${statusMeta.dotClass}`}
              />
            )}
            <span className={`relative inline-flex h-2 w-2 rounded-full ${statusMeta.dotClass}`} />
          </span>
          {statusMeta.label}
        </span>

        {/* Reset sandbox */}
        <button
          type="button"
          disabled={isStreaming || isResetting}
          onClick={onResetSandbox}
          className="inline-flex items-center gap-1.5 rounded-xl border border-slate-200/90 bg-white px-3 py-1.5 text-xs font-medium text-slate-700 shadow-sm transition hover:border-slate-300 hover:bg-slate-50 hover:text-slate-900 disabled:cursor-not-allowed disabled:opacity-50"
        >
          <RotateCcw className={`h-3.5 w-3.5 ${isResetting ? 'animate-spin text-indigo-600' : ''}`} />
          重置演示数据
        </button>
      </div>
    </header>
  )
}
