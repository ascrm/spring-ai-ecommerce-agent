import { useState } from 'react'
import { Check, ChevronDown, ChevronUp, Copy, FileText, Package, Truck, X } from 'lucide-react'
import type { CustomerOrder, OrderStatus, RefundTicket, TicketStatus } from '../types'

interface DataLedgerPanelProps {
  currentUserId: string
  orders: CustomerOrder[]
  tickets: RefundTicket[]
  onApproveTicket: (ticketNo: string) => void
  onRejectTicket: (ticketNo: string, reason: string) => void
  onCopyOrderNo: (orderNo: string) => void
}

interface LogisticsNode {
  time: string
  desc: string
}

const ORDER_STATUS_META: Record<OrderStatus, { label: string; cls: string }> = {
  IN_TRANSIT: { label: '运输中', cls: 'bg-sky-50 text-sky-700 border-sky-200' },
  SIGNED: { label: '已签收', cls: 'bg-emerald-50 text-emerald-700 border-emerald-200' },
  CANCELLED: { label: '已取消', cls: 'bg-slate-100 text-slate-600 border-slate-200' },
  REFUNDED: { label: '已全额退款', cls: 'bg-purple-50 text-purple-700 border-purple-200' },
}

const TICKET_STATUS_META: Record<TicketStatus, { label: string; cls: string }> = {
  AUTO_APPROVED: { label: '已自动通过', cls: 'bg-emerald-50 text-emerald-700 border-emerald-200' },
  PENDING_REVIEW: { label: '待人工审核', cls: 'bg-amber-50 text-amber-700 border-amber-200' },
  APPROVED: { label: '人工已通过', cls: 'bg-indigo-50 text-indigo-700 border-indigo-200' },
  REJECTED: { label: '人工已驳回', cls: 'bg-rose-50 text-rose-700 border-rose-200' },
}

const CARD_BASE =
  'rounded-2xl border border-slate-200/80 bg-white p-4 shadow-[0_1px_2px_rgba(15,23,42,0.04),0_4px_12px_rgba(15,23,42,0.03)]'

function parseLogisticsTimeline(rawJson: string): LogisticsNode[] {
  if (!rawJson) return []
  try {
    const parsed = JSON.parse(rawJson)
    if (!Array.isArray(parsed)) return []
    return parsed.filter(
      (item): item is LogisticsNode =>
        typeof item === 'object' &&
        item !== null &&
        typeof item.time === 'string' &&
        typeof item.desc === 'string'
    )
  } catch {
    return []
  }
}

export function DataLedgerPanel({
  currentUserId,
  orders,
  tickets,
  onApproveTicket,
  onRejectTicket,
  onCopyOrderNo,
}: DataLedgerPanelProps) {
  const [expandedOrderNo, setExpandedOrderNo] = useState<string | null>(null)
  const [rejectingTicketNo, setRejectingTicketNo] = useState<string | null>(null)
  const [rejectReason, setRejectReason] = useState('')

  const handleConfirmReject = (ticketNo: string) => {
    const trimmed = rejectReason.trim()
    if (!trimmed) {
      return
    }
    onRejectTicket(ticketNo, trimmed)
    setRejectingTicketNo(null)
    setRejectReason('')
  }

  return (
    <div className="space-y-4 p-4">
      {/* Orders snapshot */}
      <div className={CARD_BASE}>
        <div className="mb-3 flex items-center justify-between">
          <h3 className="flex items-center gap-1.5 text-xs font-semibold tracking-wide text-slate-700">
            <Package className="h-3.5 w-3.5 text-indigo-600" />
            沙箱模拟订单台账
          </h3>
          <span className="rounded-full bg-slate-100 px-2 py-0.5 text-[10.5px] font-medium text-slate-500">
            共 {orders.length} 笔
          </span>
        </div>

        <div className="space-y-2.5">
          {orders.map((order) => {
            const isMine = order.userId === currentUserId
            const statusMeta = ORDER_STATUS_META[order.orderStatus]
            const isExpanded = expandedOrderNo === order.orderNo
            const timeline = isExpanded ? parseLogisticsTimeline(order.logisticsTimelineJson) : []

            return (
              <div
                key={order.orderNo}
                className={`rounded-xl border p-3 text-xs transition ${
                  isMine
                    ? 'border-indigo-200/90 bg-indigo-50/35'
                    : 'border-slate-200/80 bg-slate-50/60 opacity-85'
                }`}
              >
                <div className="flex items-center justify-between gap-2">
                  <div className="flex items-center gap-1.5">
                    <span className="font-mono font-semibold text-slate-900">
                      {order.orderNo}
                    </span>
                    <button
                      type="button"
                      onClick={() => onCopyOrderNo(order.orderNo)}
                      title="复制订单号"
                      className="rounded p-0.5 text-slate-400 transition hover:bg-white hover:text-indigo-600"
                    >
                      <Copy className="h-3 w-3" />
                    </button>
                    <span
                      className={`rounded-md px-1.5 py-0.5 text-[10px] font-semibold ${
                        isMine
                          ? 'bg-indigo-600 text-white'
                          : 'bg-slate-200 text-slate-600'
                      }`}
                    >
                      {order.userId === 'user_a' ? '用户 A' : '用户 B'}
                      {isMine ? ' · 当前账号' : ''}
                    </span>
                  </div>
                  <span
                    className={`rounded-md border px-2 py-0.5 text-[10.5px] font-medium ${statusMeta.cls}`}
                  >
                    {statusMeta.label}
                  </span>
                </div>

                <div className="mt-2 flex items-center justify-between">
                  <span className="font-semibold text-slate-800">{order.productName}</span>
                  <span className="text-sm font-bold tabular-nums text-slate-900">
                    ¥{Number(order.paidAmount).toFixed(2)}
                  </span>
                </div>

                <div className="mt-1.5 flex items-center justify-between gap-2 text-[11px] text-slate-500">
                  <span className="truncate">
                    {order.logisticsCompany}（{order.trackingNo}）：{order.logisticsLatest}
                  </span>
                  <button
                    type="button"
                    onClick={() =>
                      setExpandedOrderNo(isExpanded ? null : order.orderNo)
                    }
                    className="inline-flex shrink-0 items-center gap-0.5 rounded-md bg-white px-2 py-0.5 text-[10.5px] font-medium text-indigo-600 ring-1 ring-slate-200/80 transition hover:bg-indigo-50"
                  >
                    <Truck className="h-3 w-3" />
                    {isExpanded ? '收起轨迹' : '物流轨迹'}
                    {isExpanded ? (
                      <ChevronUp className="h-3 w-3" />
                    ) : (
                      <ChevronDown className="h-3 w-3" />
                    )}
                  </button>
                </div>

                {isExpanded && timeline.length > 0 && (
                  <div className="animate-fade-slide-in mt-2.5 border-t border-slate-200/70 pt-2.5">
                    <div className="relative space-y-2 pl-4 before:absolute before:bottom-1.5 before:left-[5px] before:top-1.5 before:w-px before:bg-slate-200">
                      {timeline.map((node, idx) => (
                        <div key={idx} className="relative text-[11px]">
                          <span
                            className={`absolute -left-[14px] top-1.5 h-2 w-2 rounded-full ${
                              idx === 0
                                ? 'bg-indigo-600 ring-2 ring-indigo-100'
                                : 'bg-slate-300'
                            }`}
                          />
                          <div
                            className={
                              idx === 0 ? 'font-medium text-slate-800' : 'text-slate-500'
                            }
                          >
                            {node.desc}
                          </div>
                          <div className="tabular-nums text-[10px] text-slate-400">
                            {node.time}
                          </div>
                        </div>
                      ))}
                    </div>
                  </div>
                )}
              </div>
            )
          })}
        </div>
      </div>

      {/* Refund tickets ledger */}
      <div className={CARD_BASE}>
        <div className="mb-3 flex items-center justify-between">
          <h3 className="flex items-center gap-1.5 text-xs font-semibold tracking-wide text-slate-700">
            <FileText className="h-3.5 w-3.5 text-amber-500" />
            售后工单与人工审批台账
          </h3>
          <span className="rounded-full bg-slate-100 px-2 py-0.5 text-[10.5px] font-medium text-slate-500">
            共 {tickets.length} 笔
          </span>
        </div>

        {tickets.length === 0 ? (
          <div className="rounded-xl border border-dashed border-slate-200 bg-slate-50/50 py-7 text-center text-xs text-slate-400">
            暂未产生售后工单。触发 29 元自动退款或 299 元大额风控挂起后可在此审批。
          </div>
        ) : (
          <div className="space-y-2.5">
            {tickets.map((ticket) => {
              const statusMeta = TICKET_STATUS_META[ticket.status]
              const isPending = ticket.status === 'PENDING_REVIEW'
              const isRejecting = rejectingTicketNo === ticket.ticketNo

              return (
                <div
                  key={ticket.ticketNo}
                  className={`animate-fade-slide-in rounded-xl border p-3 text-xs ${
                    isPending
                      ? 'border-amber-200/90 bg-amber-50/35'
                      : 'border-slate-200/80 bg-slate-50/60'
                  }`}
                >
                  <div className="flex items-center justify-between gap-2">
                    <span className="font-mono font-semibold text-slate-900">
                      {ticket.ticketNo}
                    </span>
                    <span
                      className={`rounded-md border px-2 py-0.5 text-[10.5px] font-medium ${statusMeta.cls}`}
                    >
                      {statusMeta.label}
                    </span>
                  </div>

                  <div className="mt-2 grid grid-cols-2 gap-1.5 text-[11px] text-slate-600">
                    <div>
                      关联订单：<span className="font-mono text-slate-800">{ticket.orderNo}</span>
                    </div>
                    <div className="text-right font-bold tabular-nums text-slate-900">
                      ¥{Number(ticket.amount).toFixed(2)}
                    </div>
                    <div>
                      类型：{ticket.refundType === 'REFUND_ONLY' ? '仅退款' : '退货退款'}
                    </div>
                    <div className="text-right">原因：{ticket.reason}</div>
                  </div>

                  <div className="mt-2 rounded-lg border border-slate-200/70 bg-white px-2.5 py-1.5 text-[11px] text-slate-600">
                    命中规则：<span className="font-medium text-slate-800">{ticket.riskRuleHit}</span>
                  </div>

                  {ticket.reviewRemark && (
                    <div className="mt-1.5 text-[11px] text-slate-500">
                      审核备注：{ticket.reviewRemark}
                    </div>
                  )}

                  {isPending && (
                    <div className="mt-2.5 border-t border-amber-200/70 pt-2.5">
                      {isRejecting ? (
                        <div className="flex items-center gap-1.5">
                          <input
                            type="text"
                            value={rejectReason}
                            onChange={(e) => setRejectReason(e.target.value)}
                            placeholder="请输入驳回原因（必填）"
                            className="flex-1 rounded-lg border border-slate-300 bg-white px-2.5 py-1.5 text-xs focus:border-rose-400 focus:outline-none"
                          />
                          <button
                            type="button"
                            disabled={!rejectReason.trim()}
                            onClick={() => handleConfirmReject(ticket.ticketNo)}
                            className="rounded-lg bg-rose-600 px-2.5 py-1.5 text-xs font-medium text-white hover:bg-rose-700 disabled:opacity-50"
                          >
                            确认驳回
                          </button>
                          <button
                            type="button"
                            onClick={() => {
                              setRejectingTicketNo(null)
                              setRejectReason('')
                            }}
                            className="rounded-lg border border-slate-300 bg-white px-2.5 py-1.5 text-xs text-slate-600 hover:bg-slate-100"
                          >
                            取消
                          </button>
                        </div>
                      ) : (
                        <div className="flex items-center gap-2">
                          <button
                            type="button"
                            onClick={() => onApproveTicket(ticket.ticketNo)}
                            className="inline-flex flex-1 items-center justify-center gap-1 rounded-lg bg-emerald-600 px-3 py-1.5 text-xs font-medium text-white shadow-sm transition hover:bg-emerald-700"
                          >
                            <Check className="h-3.5 w-3.5" />
                            审批通过
                          </button>
                          <button
                            type="button"
                            onClick={() => {
                              setRejectingTicketNo(ticket.ticketNo)
                              setRejectReason('')
                            }}
                            className="inline-flex flex-1 items-center justify-center gap-1 rounded-lg border border-rose-200 bg-white px-3 py-1.5 text-xs font-medium text-rose-700 transition hover:bg-rose-50"
                          >
                            <X className="h-3.5 w-3.5" />
                            驳回申请
                          </button>
                        </div>
                      )}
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
