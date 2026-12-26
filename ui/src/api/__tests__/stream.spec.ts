import { afterEach, describe, expect, it, vi } from 'vitest'
import { streamAssistantDocument } from '../stream'
import type { AssistantChatRequest } from '@/editor/types'

const payload: AssistantChatRequest = {
  instruction: '請寫一篇文章',
  scope: 'document',
  title: '測試文章',
  documentHtml: '',
  documentContext: '',
  selectionText: '',
  selectionHtml: '',
  selectionKind: '',
  locale: 'zh-TW',
  history: [],
}

function mockStream(chunks: string[]) {
  const encoder = new TextEncoder()
  const queue = chunks.map((chunk) => encoder.encode(chunk))
  const reader = {
    read: vi.fn(async () => {
      const value = queue.shift()
      return value ? { done: false, value } : { done: true, value: undefined }
    }),
  }
  vi.stubGlobal(
    'fetch',
    vi.fn().mockResolvedValue({
      ok: true,
      body: { getReader: () => reader },
    })
  )
}

afterEach(() => {
  vi.unstubAllGlobals()
})

describe('streamAssistantDocument', () => {
  it('parses status, reasoning, snapshot, and done SSE frames', async () => {
    mockStream([
      'data: {"type":"status","message":"正在理解指示並讀取文章上下文"}\n\n',
      'data: {"type":"reasoning","reasoning":"先分析文章上下文","chars":8}\n\n',
      'data: {"type":"snapshot","html":"<p>第一段","chars":3}\n\n',
      'data: {"type":"done","html":"<p>第一段</p>","chars":3,"reasoning":"先分析文章上下文"}\n\n',
    ])
    const statuses: string[] = []
    const reasonings: string[] = []
    const snapshots: string[] = []
    const done: string[] = []

    await streamAssistantDocument(payload, {
      onStatus: (event) => statuses.push(event.message),
      onReasoning: (event) => reasonings.push(event.reasoning),
      onSnapshot: (event) => snapshots.push(event.html),
      onDone: (event) => done.push(event.html),
    })

    expect(statuses).toEqual(['正在理解指示並讀取文章上下文'])
    expect(reasonings).toEqual(['先分析文章上下文'])
    expect(snapshots).toEqual(['<p>第一段'])
    expect(done).toEqual(['<p>第一段</p>'])
    expect(fetch).toHaveBeenCalledWith(
      expect.stringContaining('/assistant/-/stream'),
      expect.objectContaining({ method: 'POST' })
    )
  })

  it('rejects when the server emits an error frame', async () => {
    mockStream(['data: {"type":"error","message":"模型暫時無法使用"}\n\n'])

    await expect(
      streamAssistantDocument(payload, {
        onSnapshot: () => undefined,
        onDone: () => undefined,
      })
    ).rejects.toThrow('模型暫時無法使用')
  })
})