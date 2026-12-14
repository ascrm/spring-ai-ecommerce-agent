import type { ReactNode } from 'react'

interface MessageContentProps {
  content: string
  variant?: 'light' | 'dark'
  showStreamingCursor?: boolean
}

const INLINE_TOKEN_RE =
  /(\*\*[^*]+\*\*|`[^`]+`|《[^》]+》|\b(?:ORD|RFD)\d+\b)/g

function renderInlineTokens(text: string, variant: 'light' | 'dark'): ReactNode[] {
  const parts = text.split(INLINE_TOKEN_RE)
  return parts.map((part, idx) => {
    if (!part) return null

    if (part.startsWith('**') && part.endsWith('**') && part.length > 4) {
      return (
        <strong
          key={idx}
          className={
            variant === 'dark' ? 'font-semibold text-white' : 'font-semibold text-slate-950'
          }
        >
          {part.slice(2, -2)}
        </strong>
      )
    }

    if (part.startsWith('`') && part.endsWith('`') && part.length > 2) {
      return (
        <code
          key={idx}
          className={`rounded px-1.5 py-0.5 font-mono text-[12px] ${
            variant === 'dark'
              ? 'bg-white/15 text-slate-100'
              : 'border border-slate-200/80 bg-slate-100 text-slate-800'
          }`}
        >
          {part.slice(1, -1)}
        </code>
      )
    }

    if (part.startsWith('《') && part.endsWith('》')) {
      return (
        <span
          key={idx}
          className={`mx-0.5 inline-flex items-center rounded-md px-1.5 py-0.5 text-[12px] font-medium ${
            variant === 'dark'
              ? 'bg-indigo-400/25 text-indigo-100 ring-1 ring-indigo-300/40'
              : 'bg-indigo-50 text-indigo-700 ring-1 ring-indigo-200/80'
          }`}
        >
          {part}
        </span>
      )
    }

    if (/^(ORD|RFD)\d+$/.test(part)) {
      return (
        <span
          key={idx}
          className={`mx-0.5 inline-flex items-center rounded px-1.5 py-0.5 font-mono text-[12px] font-medium ${
            variant === 'dark'
              ? 'bg-white/15 text-white ring-1 ring-white/25'
              : 'border border-slate-200/90 bg-slate-100/90 text-slate-800'
          }`}
        >
          {part}
        </span>
      )
    }

    return part
  })
}

export function MessageContent({
  content,
  variant = 'light',
  showStreamingCursor = false,
}: MessageContentProps) {
  const lines = content.split(/\r?\n/)

  return (
    <div className="space-y-1.5 text-[13.5px] leading-relaxed">
      {lines.map((line, lineIdx) => {
        const isLastLine = lineIdx === lines.length - 1
        const cursorNode =
          showStreamingCursor && isLastLine ? (
            <span
              aria-hidden="true"
              className="animate-cursor-blink ml-1 inline-block h-3.5 w-[2px] translate-y-[2px] rounded-full bg-indigo-500"
            />
          ) : null

        const trimmed = line.trim()
        if (!trimmed) {
          return (
            <div key={lineIdx} className="h-1">
              {cursorNode}
            </div>
          )
        }

        const bulletMatch = trimmed.match(/^([-*•])\s+(.*)$/)
        if (bulletMatch) {
          return (
            <div key={lineIdx} className="flex items-start gap-2 pl-1">
              <span
                className={`mt-2 h-1.5 w-1.5 shrink-0 rounded-full ${
                  variant === 'dark' ? 'bg-slate-300' : 'bg-indigo-400'
                }`}
              />
              <div className="flex-1">
                {renderInlineTokens(bulletMatch[2], variant)}
                {cursorNode}
              </div>
            </div>
          )
        }

        const orderedMatch = trimmed.match(/^(\d+\.)\s+(.*)$/)
        if (orderedMatch) {
          return (
            <div key={lineIdx} className="flex items-start gap-1.5 pl-0.5">
              <span
                className={`shrink-0 font-mono text-xs font-semibold leading-relaxed ${
                  variant === 'dark' ? 'text-indigo-200' : 'text-indigo-600'
                }`}
              >
                {orderedMatch[1]}
              </span>
              <div className="flex-1">
                {renderInlineTokens(orderedMatch[2], variant)}
                {cursorNode}
              </div>
            </div>
          )
        }

        return (
          <p key={lineIdx} className="break-words">
            {renderInlineTokens(line, variant)}
            {cursorNode}
          </p>
        )
      })}
    </div>
  )
}
