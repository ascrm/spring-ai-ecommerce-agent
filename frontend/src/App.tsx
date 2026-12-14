import { useCallback, useEffect, useRef, useState } from 'react'
import { BarChart3, ClipboardList, FlaskConical, Loader2 } from 'lucide-react'
import {
  approveTicket,
  closeSession,
  fetchWorkspaceBootstrap,
  rejectTicket,
  releaseSession,
  resetSandboxData,
  sendHumanReply,
  streamChatMessage,
  takeoverSession,
} from './api/client'
import { ChatPanel } from './components/ChatPanel'
import { DataLedgerPanel } from './components/DataLedgerPanel'
import { DecisionInsightPanel } from './components/DecisionInsightPanel'
import { EvalCenterPanel } from './components/EvalCenterPanel'
import { ToastBanner, type ToastState } from './components/ToastBanner'
import { TopControlBar } from './components/TopControlBar'
import type {
  ChatMessage,
  SessionStatus,
  WorkspaceBootstrapResponse,
} from './types'

export default function App() {
  const [currentUserId, setCurrentUserId] = useState<string>('user_a')
  const [workspace, setWorkspace] = useState<WorkspaceBootstrapResponse | null>(null)
  const [loading, setLoading] = useState<boolean>(true)
  const [errorBanner, setErrorBanner] = useState<string | null>(null)

  const [isStreaming, setIsStreaming] = useState<boolean>(false)
  const [isResetting, setIsResetting] = useState<boolean>(false)
  const [stageText, setStageText] = useState<string | null>(null)
  const [composerDraft, setComposerDraft] = useState<string>('')
  const [rightTab, setRightTab] = useState<'INSIGHT' | 'LEDGER' | 'EVAL'>('INSIGHT')
  const [toast, setToast] = useState<ToastState | null>(null)
  const toastTimerRef = useRef<number | null>(null)

  const showToast = useCallback((type: ToastState['type'], text: string) => {
    if (toastTimerRef.current !== null) {
      window.clearTimeout(toastTimerRef.current)
    }
    setToast({ id: Date.now(), type, text })
    toastTimerRef.current = window.setTimeout(() => {
      setToast(null)
    }, 3000)
  }, [])

  const loadWorkspace = useCallback(async (userId: string) => {
    try {
      setErrorBanner(null)
      const data = await fetchWorkspaceBootstrap(userId)
      setWorkspace(data)
    } catch (err) {
      setErrorBanner(err instanceof Error ? err.message : '加载工作台失败，请确认后端服务已启动')
    } finally {
      setLoading(false)
    }
  }, [])

  useEffect(() => {
    void loadWorkspace(currentUserId)
  }, [currentUserId, loadWorkspace])

  const handleSwitchUser = (userId: string) => {
    if (userId === currentUserId || isStreaming) {
      return
    }
    setComposerDraft('')
    setCurrentUserId(userId)
    showToast('info', userId === 'user_a' ? '已切换至测试用户 A' : '已切换至测试用户 B')
  }

  const handleResetSandbox = async () => {
    setIsResetting(true)
    setErrorBanner(null)
    try {
      const data = await resetSandboxData(currentUserId)
      setWorkspace(data)
      setComposerDraft('')
      showToast('success', '演示沙箱数据已重置为初始状态')
    } catch (err) {
      setErrorBanner(err instanceof Error ? err.message : '重置演示数据失败')
    } finally {
      setIsResetting(false)
    }
  }

  const handleSendUserMessage = async (text: string) => {
    if (!workspace?.currentUser) {
      setErrorBanner('未加载到当前用户信息，请确认后端 8080 端口正常后刷新页面或点击“重置演示数据”')
      return
    }
    const activeUserId = workspace.currentUser.userId
    const activeSessionId = workspace.session?.sessionId

    const userMsgId = `local-user-${Date.now()}`
    const aiMsgId = `local-ai-${Date.now()}`

    const optimisticUserMsg: ChatMessage = {
      id: userMsgId,
      sessionId: activeSessionId ?? '',
      senderRole: 'USER',
      content: text,
      createdAt: new Date().toISOString(),
    }

    setWorkspace((prev) =>
      prev
        ? {
            ...prev,
            messages: [...prev.messages, optimisticUserMsg],
          }
        : prev
    )

    setIsStreaming(true)
    setStageText('正在连接智能客服引擎…')
    setErrorBanner(null)

    try {
      await streamChatMessage(
        {
          sessionId: activeSessionId,
          userId: activeUserId,
          message: text,
        },
        {
          onStage: (stage) => {
            setStageText(stage)
          },
          onToken: (token) => {
            if (!token) {
              return
            }
            setStageText(null)
            setWorkspace((prev) => {
              if (!prev) return prev
              const exists = prev.messages.some((m) => m.id === aiMsgId)
              if (!exists) {
                const aiMsg: ChatMessage = {
                  id: aiMsgId,
                  sessionId: prev.session?.sessionId ?? '',
                  senderRole: 'AI',
                  content: token,
                  createdAt: new Date().toISOString(),
                }
                return { ...prev, messages: [...prev.messages, aiMsg] }
              }
              return {
                ...prev,
                messages: prev.messages.map((m) =>
                  m.id === aiMsgId ? { ...m, content: m.content + token } : m
                ),
              }
            })
          },
          onTrace: (snapshot) => {
            setWorkspace((prev) =>
              prev
                ? {
                    ...prev,
                    latestTrace: snapshot,
                    session: prev.session
                      ? { ...prev.session, status: snapshot.sessionStatus }
                      : prev.session,
                  }
                : prev
            )
          },
          onSilent: (payload) => {
            setStageText(null)
            const sysMsg: ChatMessage = {
              id: `local-silent-${Date.now()}`,
              sessionId: activeSessionId ?? '',
              senderRole: 'SYSTEM',
              content: payload.message,
              createdAt: new Date().toISOString(),
            }
            setWorkspace((prev) =>
              prev ? { ...prev, messages: [...prev.messages, sysMsg] } : prev
            )
          },
          onError: (msg) => {
            setErrorBanner(msg)
          },
          onDone: () => {
            void loadWorkspace(activeUserId)
          },
        }
      )
    } catch (err) {
      setErrorBanner(err instanceof Error ? err.message : '流式对话异常')
    } finally {
      setIsStreaming(false)
      setStageText(null)
    }
  }

  const handleTakeover = async () => {
    if (!workspace?.session) return
    try {
      await takeoverSession(workspace.session.sessionId)
      await loadWorkspace(currentUserId)
      showToast('success', '人工坐席已接入会话，AI 已静默锁定')
    } catch (err) {
      setErrorBanner(err instanceof Error ? err.message : '接入会话失败')
    }
  }

  const handleSendHumanReply = async (text: string) => {
    if (!workspace?.session) return
    try {
      await sendHumanReply(workspace.session.sessionId, text)
      await loadWorkspace(currentUserId)
    } catch (err) {
      setErrorBanner(err instanceof Error ? err.message : '发送人工消息失败')
    }
  }

  const handleReleaseHuman = async () => {
    if (!workspace?.session) return
    try {
      await releaseSession(workspace.session.sessionId)
      await loadWorkspace(currentUserId)
      showToast('info', '已结束人工接待，会话已释放回 AI')
    } catch (err) {
      setErrorBanner(err instanceof Error ? err.message : '结束人工服务失败')
    }
  }

  const handleCloseSession = async () => {
    if (!workspace?.session) return
    try {
      await closeSession(workspace.session.sessionId)
      await loadWorkspace(currentUserId)
      showToast('info', '当前会话已结束')
    } catch (err) {
      setErrorBanner(err instanceof Error ? err.message : '结束会话失败')
    }
  }

  const handleApproveTicket = async (ticketNo: string) => {
    try {
      await approveTicket(ticketNo, '人工坐席核验通过，同意原路退款')
      await loadWorkspace(currentUserId)
      showToast('success', `工单 ${ticketNo} 已审批通过，结果已同步通知消费者`)
    } catch (err) {
      setErrorBanner(err instanceof Error ? err.message : '审批工单失败')
    }
  }

  const handleRejectTicket = async (ticketNo: string, reason: string) => {
    try {
      await rejectTicket(ticketNo, reason)
      await loadWorkspace(currentUserId)
      showToast('info', `工单 ${ticketNo} 已驳回，原因已同步通知消费者`)
    } catch (err) {
      setErrorBanner(err instanceof Error ? err.message : '驳回工单失败')
    }
  }

  const handleCopyOrderNo = (orderNo: string) => {
    void navigator.clipboard.writeText(orderNo).then(() => {
      showToast('success', `已复制订单号 ${orderNo}`)
    })
  }

  const sessionStatus: SessionStatus =
    workspace?.session?.status ?? 'AI_HANDLING'

  const pendingTicketCount =
    workspace?.tickets.filter((t) => t.status === 'PENDING_REVIEW').length ?? 0

  if (loading) {
    return (
      <div className="flex h-screen items-center justify-center bg-[#F4F6F9] text-sm text-slate-500">
        <Loader2 className="mr-2 h-4 w-4 animate-spin text-indigo-600" />
        正在初始化智能客服演示工作台…
      </div>
    )
  }

  return (
    <div className="flex h-screen flex-col overflow-hidden bg-[#F4F6F9]">
      <TopControlBar
        users={workspace?.users ?? []}
        currentUserId={currentUserId}
        sessionStatus={sessionStatus}
        isStreaming={isStreaming}
        isResetting={isResetting}
        onSwitchUser={handleSwitchUser}
        onResetSandbox={() => void handleResetSandbox()}
      />

      {errorBanner && (
        <div className="animate-fade-slide-in flex items-center justify-between border-b border-rose-200 bg-rose-50 px-5 py-2 text-xs text-rose-800">
          <span>{errorBanner}</span>
          <button
            type="button"
            onClick={() => setErrorBanner(null)}
            className="font-medium underline hover:text-rose-950"
          >
            关闭
          </button>
        </div>
      )}

      {/* Main 60% / 40% dual-pane workspace */}
      <main className="grid min-h-0 flex-1 grid-cols-1 lg:grid-cols-12">
        {/* Left 60% (7 of 12 cols): interactive conversation workbench */}
        <div className="min-h-0 border-r border-slate-200/80 lg:col-span-7">
          <ChatPanel
            messages={workspace?.messages ?? []}
            sessionStatus={sessionStatus}
            currentUserName={workspace?.currentUser?.displayName ?? '测试用户 A'}
            isStreaming={isStreaming}
            stageText={stageText}
            composerDraft={composerDraft}
            onComposerDraftChange={setComposerDraft}
            onSendUserMessage={(t) => void handleSendUserMessage(t)}
            onSendHumanReply={(t) => void handleSendHumanReply(t)}
            onTakeover={() => void handleTakeover()}
            onReleaseHuman={() => void handleReleaseHuman()}
            onCloseSession={() => void handleCloseSession()}
            onResetSandbox={() => void handleResetSandbox()}
            onCopySuccess={() => showToast('success', '已复制消息内容')}
          />
        </div>

        {/* Right 40% (5 of 12 cols): insight & ticket ledger tabs */}
        <aside className="flex min-h-0 flex-col bg-[#F4F6F9] lg:col-span-5">
          <div className="flex items-center gap-1 border-b border-slate-200/80 bg-white px-4 py-2">
            <button
              type="button"
              onClick={() => setRightTab('INSIGHT')}
              className={`inline-flex items-center gap-1.5 rounded-xl px-3 py-1.5 text-xs font-semibold transition ${
                rightTab === 'INSIGHT'
                  ? 'bg-indigo-50 text-indigo-700 ring-1 ring-indigo-200/80'
                  : 'text-slate-500 hover:bg-slate-100/70 hover:text-slate-800'
              }`}
            >
              <BarChart3 className="h-3.5 w-3.5" />
              实时决策透视面板
            </button>
            <button
              type="button"
              onClick={() => setRightTab('LEDGER')}
              className={`inline-flex items-center gap-1.5 rounded-xl px-3 py-1.5 text-xs font-semibold transition ${
                rightTab === 'LEDGER'
                  ? 'bg-indigo-50 text-indigo-700 ring-1 ring-indigo-200/80'
                  : 'text-slate-500 hover:bg-slate-100/70 hover:text-slate-800'
              }`}
            >
              <ClipboardList className="h-3.5 w-3.5" />
              业务数据与工单台账
              {pendingTicketCount > 0 && (
                <span className="inline-flex items-center justify-center rounded-full bg-amber-500 px-1.5 py-0.5 text-[10px] font-bold text-white">
                  {pendingTicketCount}
                </span>
              )}
            </button>
            <button
              type="button"
              onClick={() => setRightTab('EVAL')}
              className={`inline-flex items-center gap-1.5 rounded-xl px-3 py-1.5 text-xs font-semibold transition ${
                rightTab === 'EVAL'
                  ? 'bg-indigo-50 text-indigo-700 ring-1 ring-indigo-200/80'
                  : 'text-slate-500 hover:bg-slate-100/70 hover:text-slate-800'
              }`}
            >
              <FlaskConical className="h-3.5 w-3.5" />
              评测中心
            </button>
          </div>

          <div className="min-h-0 flex-1 overflow-y-auto">
            {rightTab === 'INSIGHT' ? (
              <DecisionInsightPanel
                trace={workspace?.latestTrace ?? null}
                sessionStatus={sessionStatus}
                onTakeover={() => void handleTakeover()}
                onFillHumanDraft={(openingText) => {
                  setComposerDraft(openingText)
                  showToast('info', '已将推荐安抚话术填入输入框')
                }}
              />
            ) : rightTab === 'LEDGER' ? (
              <DataLedgerPanel
                currentUserId={currentUserId}
                orders={workspace?.orders ?? []}
                tickets={workspace?.tickets ?? []}
                onApproveTicket={(no) => void handleApproveTicket(no)}
                onRejectTicket={(no, reason) => void handleRejectTicket(no, reason)}
                onCopyOrderNo={handleCopyOrderNo}
              />
            ) : (
              <EvalCenterPanel
                isChatStreaming={isStreaming}
                onEvalCompleted={() => void loadWorkspace(currentUserId)}
                onToast={showToast}
              />
            )}
          </div>
        </aside>
      </main>

      <ToastBanner toast={toast} onDismiss={() => setToast(null)} />
    </div>
  )
}
