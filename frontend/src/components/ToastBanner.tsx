import { CheckCircle2, Info, X, XCircle } from 'lucide-react'

export interface ToastState {
  id: number
  type: 'success' | 'info' | 'error'
  text: string
}

interface ToastBannerProps {
  toast: ToastState | null
  onDismiss: () => void
}

const STYLE_MAP = {
  success: {
    container: 'border-emerald-200 bg-white text-emerald-900 shadow-lg shadow-emerald-950/5',
    icon: CheckCircle2,
    iconCls: 'text-emerald-600',
  },
  info: {
    container: 'border-indigo-200 bg-white text-slate-800 shadow-lg shadow-indigo-950/5',
    icon: Info,
    iconCls: 'text-indigo-600',
  },
  error: {
    container: 'border-rose-200 bg-white text-rose-900 shadow-lg shadow-rose-950/5',
    icon: XCircle,
    iconCls: 'text-rose-600',
  },
}

export function ToastBanner({ toast, onDismiss }: ToastBannerProps) {
  if (!toast) {
    return null
  }
  const style = STYLE_MAP[toast.type]
  const Icon = style.icon

  return (
    <div className="pointer-events-none fixed bottom-5 right-5 z-50">
      <div
        key={toast.id}
        className={`animate-fade-slide-in pointer-events-auto flex items-center gap-2 rounded-xl border px-3.5 py-2.5 text-xs font-medium ${style.container}`}
      >
        <Icon className={`h-4 w-4 shrink-0 ${style.iconCls}`} />
        <span>{toast.text}</span>
        <button
          type="button"
          onClick={onDismiss}
          className="ml-1 rounded p-0.5 text-slate-400 transition hover:bg-slate-100 hover:text-slate-600"
          aria-label="关闭提示"
        >
          <X className="h-3.5 w-3.5" />
        </button>
      </div>
    </div>
  )
}
