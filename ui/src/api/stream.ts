import type { AssistantChatRequest, AssistantStreamEvent } from '@/editor/types'

const BASE_PATH = '/apis/console.api.halo-ai-editor.halo.run/v1alpha1'

interface StreamCallbacks {
  onStatus?: (event: AssistantStreamEvent) => void
  onReasoning?: (event: AssistantStreamEvent) => void
  onSnapshot: (event: AssistantStreamEvent) => void
  onDone: (event: AssistantStreamEvent) => void
}

export async function streamAssistantDocument(
  payload: AssistantChatRequest,
  callbacks: StreamCallbacks,
  signal?: AbortSignal
): Promise<void> {
  const response = await fetch(`${BASE_PATH}/assistant/-/stream`, {
    method: 'POST',
    credentials: 'include',
    headers: {
      Accept: 'text/event-stream',
      'Content-Type': 'application/json',
      'X-Requested-With': 'XMLHttpRequest',
    },
    body: JSON.stringify(payload),
    signal,
  })

  if (!response.ok) {
    throw await responseError(response)
  }
  if (!response.body) {
    throw new Error('瀏覽器不支援即時串流，請改用最新版 Chrome、Edge 或 Firefox。')
  }

  const reader = response.body.getReader()
  const decoder = new TextDecoder()
  let buffer = ''

  while (true) {
    const { done, value } = await reader.read()
    buffer += decoder.decode(value, { stream: !done })

    let boundary = buffer.indexOf('\n\n')
    while (boundary >= 0) {
      const frame = buffer.slice(0, boundary)
      buffer = buffer.slice(boundary + 2)
      const event = parseFrame(frame)
      if (event) {
        dispatchEvent(event, callbacks)
      }
      boundary = buffer.indexOf('\n\n')
    }

    if (done) {
      break
    }
  }

  if (buffer.trim()) {
    const event = parseFrame(buffer)
    if (event) {
      dispatchEvent(event, callbacks)
    }
  }
}

function dispatchEvent(event: AssistantStreamEvent, callbacks: StreamCallbacks): void {
  if (event.type === 'error') {
    throw new Error(event.message || 'AI 串流中斷，請稍後再試。')
  }
  if (event.type === 'status') {
    callbacks.onStatus?.(event)
  } else if (event.type === 'reasoning') {
    callbacks.onReasoning?.(event)
  } else if (event.type === 'snapshot') {
    callbacks.onSnapshot(event)
  } else if (event.type === 'done') {
    callbacks.onDone(event)
  }
}

function parseFrame(frame: string): AssistantStreamEvent | null {
  const data = frame
    .split(/\r?\n/)
    .filter((line) => line.startsWith('data:'))
    .map((line) => line.slice(5).trimStart())
    .join('\n')
    .trim()
  if (!data) {
    return null
  }
  try {
    const parsed = JSON.parse(data) as Partial<AssistantStreamEvent>
    if (!parsed.type) {
      return null
    }
    return {
      type: parsed.type,
      html: parsed.html || '',
      chars: Number(parsed.chars || 0),
      message: parsed.message || '',
      model: parsed.model || '',
      summary: parsed.summary || '',
      reasoning: parsed.reasoning || '',
    }
  } catch {
    return null
  }
}

async function responseError(response: Response): Promise<Error> {
  let message = `AI 串流請求失敗（HTTP ${response.status}），請稍後再試。`
  try {
    const data = (await response.json()) as { error?: string; message?: string }
    message = data.error || data.message || message
  } catch {
    // Authentication or reverse proxies may return an empty/non-JSON body.
  }
  if (response.status === 401) {
    return new Error('登入狀態已失效，請重新整理頁面後再試。')
  }
  if (response.status === 403) {
    return new Error('目前帳號沒有使用 AI 功能的權限，請聯絡管理員開通文章管理權限。')
  }
  return new Error(message)
}