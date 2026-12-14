import { useEffect, useRef, useState, type FormEvent } from 'react'
import {
  Bot,
  Check,
  Copy,
  Headset,
  Loader2,
  Lock,
  Power,
  Send,
  User,
  UserCheck,
  XCircle,
} from 'lucide-react'
import type { ChatMessage, SessionStatus } from '../types'
import { MessageContent } from './MessageContent'
import { QuickPromptPills } from './QuickPromptPills'

interface ChatPanelProps {
  messages: ChatMessage[]
  sessionStatus: SessionStatus
  currentUserName: string
  isStreaming: boolean
  stageText: string | null
  composerDraft: string
  onComposerDraftChange: (val: string) => void
  onSendUserMessage: (text: string) => void
  onSendHumanReply: (text: string) => void
  onTakeover: () => void
  onReleaseHuman: () => void
  onCloseSession: () => void
  onResetSandbox: () => void
  onCopySuccess: () => void
}

function formatMessageTime(isoText: string): string {
  if (!isoText) return ''
  const date = new Date(isoText)
  if (Number.isNaN(date.getTime())) return ''
  return date.toLocaleTimeString('zh-CN', {
    hour: '2-digit',
    minute: '2-digit',
    hour12: false,
  })
}

export function ChatPanel({
  messages,
  sessionStatus,
  currentUserName,
  isStreaming,
  stageText,
  composerDraft,
  onComposerDraftChange,
  onSendUserMessage,
  onSendHumanReply,
  onTakeover,
  onReleaseHuman,
  onCloseSession,
  onResetSandbox,
  onCopySuccess,
}: ChatPanelProps) {
  const [humanSendMode, setHumanSendMode] = useState<'HUMAN' | 'CONSUMER'>('HUMAN')
  const [copiedId, setCopiedId] = useState<string | number | null>(null)
  const bottomRef = useRef<HTMLDivElement>(null)

  useEffect(() => {
    bottomRef.current?.scrollIntoView({ behavior: 'smooth' })
  }, [messages, stageText])

  // Default back to human mode when entering HUMAN_HANDLING
  useEffect(() => {
    if (sessionStatus === 'HUMAN_HANDLING') {
      setHumanSendMode('HUMAN')
    }
  }, [sessionStatus])

  const isHumanHandling = sessionStatus === 'HUMAN_HANDLING'
  const isQueued = sessionStatus === 'QUEUED_FOR_HUMAN'
  const isClosed = sessionStatus === 'CLOSED'

  const handleSubmit = (e: FormEvent) => {
    e.preventDefault()
    const trimmed = composerDraft.trim()
    if (!trimmed || isStreaming || isClosed) {
      return
    }
    if (isHumanHandling && humanSendMode === 'HUMAN') {
      onSendHumanReply(trimmed)
    } else {
      onSendUserMessage(trimmed)
    }
    onComposerDraftChange('')
  }

  const handleCopyMessage = (id: string | number, text: string) => {
    void navigator.clipboard.writeText(text).then(() => {
      setCopiedId(id)
      onCopySuccess()
      window.setTimeout(() => {
        setCopiedId((prev) => (prev === id ? null : prev))
      }, 1500)
    })
  }

  return (
    <section className="flex h-full flex-col bg-[#F8FAFC]">
      {/* Queue banner */}
      {isQueued && (
        <div className="animate-fade-slide-in flex items-center justify-between gap-3 border-b border-amber-200/90 bg-gradient-to-r from-amber-50 to-orange-50/70 px-4 py-2.5 text-xs text-amber-950">
          <div className="flex items-center gap-2">
            <span className="flex h-6 w-6 shrink-0 items-center justify-center rounded-full bg-amber-100 text-amber-700">
              <Lock className="h-3.5 w-3.5" />
            </span>
            <span>
              当前会话已进入 <strong>排队待接入</strong> 状态，AI 坐席已触发静默锁定。请接入人工客服专员处理。
            </span>
          </div>
          <button
            type="button"
            onClick={onTakeover}
            className="inline-flex shrink-0 items-center gap-1.5 rounded-lg bg-amber-600 px-3 py-1.5 text-xs font-medium text-white shadow-sm transition hover:bg-amber-700"
          >
            <Headset className="h-3.5 w-3.5" />
            人工坐席接入会话
          </button>
        </div>
      )}

      {/* Human takeover banner */}
      {isHumanHandling && (
        <div className="animate-fade-slide-in flex flex-wrap items-center justify-between gap-2 border-b border-emerald-200/90 bg-gradient-to-r from-emerald-50 to-teal-50/60 px-4 py-2.5 text-xs text-emerald-950">
          <div className="flex items-center gap-2">
            <span className="flex h-6 w-6 shrink-0 items-center justify-center rounded-full bg-emerald-100 text-emerald-700">
              <Headset className="h-3.5 w-3.5" />
            </span>
            <span>
              <strong>人工接管中：</strong>AI 坐席全程静默锁定，可切换下方身份验证 S06 消费者追问场景。
            </span>
          </div>
          <div className="flex items-center gap-2">
            <button
              type="button"
              onClick={onReleaseHuman}
              className="inline-flex items-center gap-1 rounded-lg border border-emerald-300/90 bg-white px-2.5 py-1 text-xs font-medium text-emerald-700 shadow-sm transition hover:bg-emerald-50"
            >
              <Power className="h-3.5 w-3.5" />
              结束人工服务
            </button>
            <button
              type="button"
              onClick={onCloseSession}
              className="inline-flex items-center gap-1 rounded-lg border border-slate-200 bg-white px-2.5 py-1 text-xs font-medium text-slate-600 shadow-sm transition hover:bg-slate-50"
            >
              <XCircle className="h-3.5 w-3.5" />
              结束会话
            </button>
          </div>
        </div>
      )}

      {/* Message stream */}
      <div className="flex-1 space-y-4 overflow-y-auto px-5 py-5">
        {messages.map((msg, idx) => {
          if (msg.senderRole === 'SYSTEM') {
            return (
              <div key={msg.id} className="animate-fade-slide-in flex justify-center py-0.5">
                <span className="inline-flex items-center gap-1.5 rounded-full border border-slate-200/80 bg-white/90 px-3 py-1 text-[11px] text-slate-500 shadow-sm">
                  <span className="h-1.5 w-1.5 rounded-full bg-slate-400" />
                  {msg.content}
                </span>
              </div>
            )
          }

          const isUser = msg.senderRole === 'USER'
          const isHuman = msg.senderRole === 'HUMAN_AGENT'
          const isActiveStreamingAi =
            isStreaming && msg.senderRole === 'AI' && idx === messages.length - 1
          const timeText = formatMessageTime(msg.createdAt)
          const isCopied = copiedId === msg.id

          return (
            <div
              key={msg.id}
              className={`animate-fade-slide-in group flex items-start gap-3 ${
                isUser ? 'flex-row-reverse' : ''
              }`}
            >
              <div
                className={`mt-0.5 flex h-8 w-8 shrink-0 items-center justify-center rounded-xl border shadow-sm ${
                  isUser
                    ? 'border-slate-800 bg-slate-900 text-white'
                    : isHuman
                      ? 'border-emerald-200 bg-emerald-50 text-emerald-700'
                      : 'border-indigo-200/90 bg-white text-indigo-600'
                }`}
              >
                {isUser ? (
                  <User className="h-4 w-4" />
                ) : isHuman ? (
                  <Headset className="h-4 w-4" />
                ) : (
                  <Bot className="h-4 w-4" />
                )}
              </div>

              <div className={`max-w-[80%] space-y-1 ${isUser ? 'flex flex-col items-end' : ''}`}>
                <div
                  className={`flex items-center gap-2 text-[11px] text-slate-400 ${
                    isUser ? 'flex-row-reverse' : ''
                  }`}
                >
                  <span
                    className={`font-medium ${
                      isUser
                        ? 'text-slate-600'
                        : isHuman
                          ? 'text-emerald-700'
                          : 'text-indigo-600'
                    }`}
                  >
                    {isUser ? currentUserName : isHuman ? '人工客服专员' : '智盾智能客服'}
                  </span>
                  {timeText && <span className="tabular-nums text-[10.5px]">{timeText}</span>}
                  {msg.content && (
                    <button
                      type="button"
                      onClick={() => handleCopyMessage(msg.id, msg.content)}
                      title="复制消息内容"
                      className="inline-flex items-center gap-0.5 rounded px-1 py-0.5 text-[10.5px] text-slate-400 opacity-0 transition hover:bg-slate-200/70 hover:text-slate-700 group-hover:opacity-100"
                    >
                      {isCopied ? (
                        <Check className="h-3 w-3 text-emerald-600" />
                      ) : (
                        <Copy className="h-3 w-3" />
                      )}
                    </button>
                  )}
                </div>

                <div
                  className={`rounded-2xl px-4 py-3 ${
                    isUser
                      ? 'rounded-tr-sm bg-slate-900 text-white shadow-sm'
                      : isHuman
                        ? 'rounded-tl-sm border border-emerald-200/90 bg-emerald-50/75 text-slate-800 shadow-[0_1px_2px_rgba(15,23,42,0.04)]'
                        : 'rounded-tl-sm border border-slate-200/80 bg-white text-slate-800 shadow-[0_1px_2px_rgba(15,23,42,0.04),0_4px_12px_rgba(15,23,42,0.03)]'
                  }`}
                >
                  {msg.content ? (
                    <MessageContent
                      content={msg.content}
                      variant={isUser ? 'dark' : 'light'}
                      showStreamingCursor={isActiveStreamingAi}
                    />
                  ) : (
                    <span className="text-xs text-slate-400">正在生成回复…</span>
                  )}
                </div>
              </div>
            </div>
          )
        })}

        {/* Live stage progress indicator */}
        {isStreaming && stageText && (
          <div className="animate-fade-slide-in flex items-center gap-2 pl-11">
            <span className="inline-flex items-center gap-2 rounded-full border border-indigo-200/80 bg-white px-3.5 py-1.5 text-xs font-medium text-indigo-700 shadow-sm">
              <Loader2 className="h-3.5 w-3.5 animate-spin text-indigo-600" />
              <span>{stageText}</span>
            </span>
          </div>
        )}

        <div ref={bottomRef} />
      </div>

      {/* Quick test prompt capsules */}
      <QuickPromptPills
        disabled={isStreaming || isClosed || (isHumanHandling && humanSendMode === 'HUMAN')}
        onTriggerPrompt={onSendUserMessage}
      />

      {/* Bottom composer */}
      <div className="border-t border-slate-200/80 bg-white px-4 py-3">
        {isClosed ? (
          <div className="flex items-center justify-between rounded-xl border border-slate-200 bg-slate-50 px-4 py-3 text-xs text-slate-600">
            <span>本次会话已结束。如需重新体验全部业务场景，请重置演示数据。</span>
            <button
              type="button"
              onClick={onResetSandbox}
              className="rounded-lg bg-slate-900 px-3 py-1.5 font-medium text-white transition hover:bg-slate-800"
            >
              重新开始演示
            </button>
          </div>
        ) : (
          <form onSubmit={handleSubmit} className="space-y-2">
            {isHumanHandling && (
              <div className="flex flex-wrap items-center justify-between gap-2 text-xs">
                <div className="inline-flex rounded-xl border border-slate-200 bg-slate-100/80 p-0.5">
                  <button
                    type="button"
                    onClick={() => setHumanSendMode('HUMAN')}
                    className={`inline-flex items-center gap-1 rounded-lg px-2.5 py-1 text-[11.5px] font-medium transition ${
                      humanSendMode === 'HUMAN'
                        ? 'bg-emerald-600 text-white shadow-sm'
                        : 'text-slate-600 hover:text-slate-900'
                    }`}
                  >
                    <Headset className="h-3 w-3" />
                    模拟人工坐席回复
                  </button>
                  <button
                    type="button"
                    onClick={() => setHumanSendMode('CONSUMER')}
                    className={`inline-flex items-center gap-1 rounded-lg px-2.5 py-1 text-[11.5px] font-medium transition ${
                      humanSendMode === 'CONSUMER'
                        ? 'bg-slate-900 text-white shadow-sm'
                        : 'text-slate-600 hover:text-slate-900'
                    }`}
                  >
                    <UserCheck className="h-3 w-3" />
                    模拟消费者继续追问（测 AI 静默）
                  </button>
                </div>
                <span className="text-[11px] text-slate-400">
                  {humanSendMode === 'HUMAN'
                    ? '当前身份：人工客服专员'
                    : '当前身份：消费者（验证 AI 不插话）'}
                </span>
              </div>
            )}

            <div className="flex items-end gap-2 rounded-2xl border border-slate-200/90 bg-slate-50/70 p-2 transition focus-within:border-indigo-400 focus-within:bg-white focus-within:ring-4 focus-within:ring-indigo-500/10">
              <textarea
                rows={2}
                value={composerDraft}
                onChange={(e) => onComposerDraftChange(e.target.value)}
                onKeyDown={(e) => {
                  if (e.key === 'Enter' && !e.shiftKey) {
                    e.preventDefault()
                    handleSubmit(e)
                  }
                }}
                placeholder={
                  isHumanHandling && humanSendMode === 'HUMAN'
                    ? '输入人工坐席回复内容…'
                    : isQueued
                      ? '会话排队中（发送消息将触发 AI 静默锁定，仅同步给人工）…'
                      : `以【${currentUserName}】身份输入咨询或售后诉求…`
                }
                className="flex-1 resize-none bg-transparent px-2 py-1 text-sm text-slate-900 placeholder:text-slate-400 focus:outline-none"
              />
              <div className="flex flex-col items-end gap-1">
                <button
                  type="submit"
                  disabled={isStreaming || !composerDraft.trim()}
                  className={`inline-flex h-9 items-center gap-1.5 rounded-xl px-4 text-xs font-semibold text-white shadow-sm transition disabled:cursor-not-allowed disabled:opacity-45 ${
                    isHumanHandling && humanSendMode === 'HUMAN'
                      ? 'bg-emerald-600 hover:bg-emerald-700'
                      : 'bg-slate-900 hover:bg-slate-800'
                  }`}
                >
                  {isStreaming ? (
                    <Loader2 className="h-3.5 w-3.5 animate-spin" />
                  ) : (
                    <Send className="h-3.5 w-3.5" />
                  )}
                  发送
                </button>
                <span className="hidden pr-0.5 text-[10px] text-slate-400 sm:inline">
                  Enter 发送 · Shift+Enter 换行
                </span>
              </div>
            </div>
          </form>
        )}
      </div>
    </section>
  )
}
