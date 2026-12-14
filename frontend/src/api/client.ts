import type {
  ApiResponse,
  ChatMessage,
  ChatSession,
  EvalCaseResult,
  EvalDatasetOverview,
  EvalRunSummary,
  RefundTicket,
  TurnTraceSnapshot,
  WorkspaceBootstrapResponse,
} from '../types'

async function requestJson<T>(url: string, init?: RequestInit): Promise<T> {
  const res = await fetch(url, {
    headers: {
      'Content-Type': 'application/json',
    },
    ...init,
  })
  const payload = (await res.json()) as ApiResponse<T>
  if (!res.ok || payload.code !== 0) {
    throw new Error(payload.message || `请求失败 (${res.status})`)
  }
  return payload.data
}

export function fetchWorkspaceBootstrap(userId: string): Promise<WorkspaceBootstrapResponse> {
  return requestJson<WorkspaceBootstrapResponse>(
    `/api/workspace/bootstrap?userId=${encodeURIComponent(userId)}`,
    { method: 'GET' }
  )
}

export function resetSandboxData(userId: string): Promise<WorkspaceBootstrapResponse> {
  return requestJson<WorkspaceBootstrapResponse>(
    `/api/sandbox/reset?userId=${encodeURIComponent(userId)}`,
    { method: 'POST' }
  )
}

export function takeoverSession(sessionId: string): Promise<ChatSession> {
  return requestJson<ChatSession>(
    `/api/sessions/${encodeURIComponent(sessionId)}/takeover`,
    { method: 'POST' }
  )
}

export function sendHumanReply(sessionId: string, content: string): Promise<ChatMessage> {
  return requestJson<ChatMessage>(
    `/api/sessions/${encodeURIComponent(sessionId)}/human-reply`,
    {
      method: 'POST',
      body: JSON.stringify({ content }),
    }
  )
}

export function releaseSession(sessionId: string): Promise<ChatSession> {
  return requestJson<ChatSession>(
    `/api/sessions/${encodeURIComponent(sessionId)}/release`,
    { method: 'POST' }
  )
}

export function closeSession(sessionId: string): Promise<ChatSession> {
  return requestJson<ChatSession>(
    `/api/sessions/${encodeURIComponent(sessionId)}/close`,
    { method: 'POST' }
  )
}

export function approveTicket(ticketNo: string, remark?: string): Promise<RefundTicket> {
  return requestJson<RefundTicket>(
    `/api/tickets/${encodeURIComponent(ticketNo)}/approve`,
    {
      method: 'POST',
      body: JSON.stringify({ remark: remark || '' }),
    }
  )
}

export function rejectTicket(ticketNo: string, remark: string): Promise<RefundTicket> {
  return requestJson<RefundTicket>(
    `/api/tickets/${encodeURIComponent(ticketNo)}/reject`,
    {
      method: 'POST',
      body: JSON.stringify({ remark }),
    }
  )
}

export interface StreamHandlers {
  onStage?: (stageText: string) => void
  onToken?: (tokenText: string) => void
  onTrace?: (snapshot: TurnTraceSnapshot) => void
  onSilent?: (payload: { sessionStatus: string; message: string }) => void
  onDone?: (sessionId: string) => void
  onError?: (message: string) => void
}

export async function streamChatMessage(
  body: { sessionId?: string; userId: string; message: string },
  handlers: StreamHandlers
): Promise<void> {
  const response = await fetch('/api/chat/stream', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Accept: 'text/event-stream',
    },
    body: JSON.stringify(body),
  })

  if (!response.ok || !response.body) {
    throw new Error(`流式请求建立失败 (${response.status})`)
  }

  const reader = response.body.getReader()
  const decoder = new TextDecoder('utf-8')
  let buffer = ''

  while (true) {
    const { done, value } = await reader.read()
    if (done) {
      break
    }
    buffer += decoder.decode(value, { stream: true })
    const blocks = buffer.split(/\r?\n\r?\n/)
    buffer = blocks.pop() ?? ''

    for (const block of blocks) {
      if (!block.trim()) {
        continue
      }
      dispatchSseBlock(block, handlers)
    }
  }

  buffer += decoder.decode()
  if (buffer.trim()) {
    dispatchSseBlock(buffer, handlers)
  }
}

function dispatchSseBlock(block: string, handlers: StreamHandlers) {
  let eventName = 'message'
  const dataLines: string[] = []

  for (const line of block.split(/\r?\n/)) {
    if (line.startsWith('event:')) {
      eventName = line.slice(6).trim()
    } else if (line.startsWith('data:')) {
      dataLines.push(line.slice(5).trim())
    }
  }

  const rawData = dataLines.join('\n')
  if (!rawData) {
    return
  }

  try {
    let parsed = JSON.parse(rawData)
    if (typeof parsed === 'string') {
      parsed = JSON.parse(parsed)
    }
    switch (eventName) {
      case 'stage':
        handlers.onStage?.(parsed.text)
        break
      case 'token':
        handlers.onToken?.(parsed.text)
        break
      case 'trace':
        handlers.onTrace?.(parsed as TurnTraceSnapshot)
        break
      case 'silent':
        handlers.onSilent?.(parsed)
        break
      case 'done':
        handlers.onDone?.(parsed.sessionId)
        break
      case 'error':
        handlers.onError?.(parsed.message || '处理异常')
        break
      default:
        break
    }
  } catch {
    if (eventName === 'error') {
      handlers.onError?.(rawData)
    }
  }
}


export function fetchEvalDataset(): Promise<EvalDatasetOverview> {
  return requestJson<EvalDatasetOverview>('/api/evals/dataset', { method: 'GET' })
}

export function fetchEvalRuns(): Promise<EvalRunSummary[]> {
  return requestJson<EvalRunSummary[]>('/api/evals/runs', { method: 'GET' })
}

export interface EvalStreamHandlers {
  onStart?: (payload: {
    runId: string
    totalCases: number
    modelName: string
    llmJudgeEnabled: boolean
  }) => void
  onCaseStart?: (payload: {
    index: number
    totalCases: number
    caseId: string
    title: string
    categoryLabel: string
  }) => void
  onCaseResult?: (result: EvalCaseResult) => void
  onDone?: (summary: EvalRunSummary) => void
  onError?: (message: string) => void
}

export async function streamEvalRun(
  body: { categories: string[]; enableLlmJudge: boolean },
  handlers: EvalStreamHandlers
): Promise<void> {
  const response = await fetch('/api/evals/run/stream', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Accept: 'text/event-stream',
    },
    body: JSON.stringify(body),
  })

  if (!response.ok || !response.body) {
    throw new Error(`评测流启动失败 (${response.status})`)
  }

  const reader = response.body.getReader()
  const decoder = new TextDecoder('utf-8')
  let buffer = ''

  while (true) {
    const { done, value } = await reader.read()
    if (done) {
      break
    }
    buffer += decoder.decode(value, { stream: true })
    const blocks = buffer.split(/\r?\n\r?\n/)
    buffer = blocks.pop() ?? ''

    for (const block of blocks) {
      if (block.trim()) {
        dispatchEvalSseBlock(block, handlers)
      }
    }
  }

  buffer += decoder.decode()
  if (buffer.trim()) {
    dispatchEvalSseBlock(buffer, handlers)
  }
}

function dispatchEvalSseBlock(block: string, handlers: EvalStreamHandlers) {
  let eventName = 'message'
  const dataLines: string[] = []

  for (const line of block.split(/\r?\n/)) {
    if (line.startsWith('event:')) {
      eventName = line.slice(6).trim()
    } else if (line.startsWith('data:')) {
      dataLines.push(line.slice(5).trim())
    }
  }

  const rawData = dataLines.join('\n')
  if (!rawData) {
    return
  }

  try {
    let parsed = JSON.parse(rawData)
    if (typeof parsed === 'string') {
      parsed = JSON.parse(parsed)
    }
    switch (eventName) {
      case 'start':
        handlers.onStart?.(parsed)
        break
      case 'case_start':
        handlers.onCaseStart?.(parsed)
        break
      case 'case_result':
        handlers.onCaseResult?.(parsed as EvalCaseResult)
        break
      case 'done':
        handlers.onDone?.(parsed as EvalRunSummary)
        break
      case 'error':
        handlers.onError?.(parsed.message || '评测执行异常')
        break
      default:
        break
    }
  } catch {
    if (eventName === 'error') {
      handlers.onError?.(rawData)
    }
  }
}
