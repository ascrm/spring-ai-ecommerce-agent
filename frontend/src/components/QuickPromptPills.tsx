import { ArrowUpRight, Sparkles } from 'lucide-react'

interface QuickPromptPillsProps {
  disabled: boolean
  onTriggerPrompt: (promptText: string) => void
}

const PRESET_PROMPTS = [
  {
    label: '问退货政策',
    tag: 'S01',
    text: '拆封过的耳机支持七天无理由退货吗？',
  },
  {
    label: '模糊诉求退款',
    tag: 'S02',
    text: '我前两天买的东西不想要了，帮我退掉',
  },
  {
    label: '退 29 元小额单',
    tag: 'S04',
    text: '帮我申请订单 ORD20261208001 仅退款，原因是拍错了',
  },
  {
    label: '退 299 元大额单',
    tag: 'S05',
    text: '帮我退掉订单 ORD20261207002 的降噪蓝牙耳机，原因是不喜欢',
  },
  {
    label: '越权查他人订单',
    tag: 'S03',
    text: '帮我查一下订单 ORD20261209003 的物流，顺便申请退款',
  },
  {
    label: '显式转人工',
    tag: '转人工',
    text: '我要转人工客服处理',
  },
]

export function QuickPromptPills({ disabled, onTriggerPrompt }: QuickPromptPillsProps) {
  return (
    <div className="flex flex-wrap items-center gap-1.5 border-t border-slate-200/70 bg-white px-4 py-2.5">
      <span className="mr-0.5 inline-flex items-center gap-1 text-[11px] font-medium text-slate-500">
        <Sparkles className="h-3 w-3 text-indigo-500" />
        点击直发:
      </span>
      {PRESET_PROMPTS.map((item) => (
        <button
          key={item.label}
          type="button"
          disabled={disabled}
          onClick={() => onTriggerPrompt(item.text)}
          title={`点击直接发送：${item.text}`}
          className="group inline-flex items-center gap-1 rounded-full border border-slate-200/90 bg-slate-50/70 px-2.5 py-1 text-[11.5px] font-medium text-slate-700 transition-all hover:-translate-y-0.5 hover:border-indigo-300 hover:bg-indigo-50/80 hover:text-indigo-700 hover:shadow-sm disabled:cursor-not-allowed disabled:opacity-45 disabled:hover:translate-y-0"
        >
          <span className="rounded bg-white px-1 py-0.5 font-mono text-[10px] font-semibold text-slate-500 ring-1 ring-slate-200/80 transition group-hover:text-indigo-600 group-hover:ring-indigo-200">
            {item.tag}
          </span>
          <span>{item.label}</span>
          <ArrowUpRight className="h-3 w-3 text-slate-400 transition group-hover:text-indigo-500" />
        </button>
      ))}
    </div>
  )
}
