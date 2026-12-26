import { afterEach, describe, expect, it, vi } from 'vitest'
import { AiAssistantController } from '../controller'
import type { AssistantChatResponse, AssistantStatus } from '@/editor/types'

const { requestAssistantEdit, streamAssistantDocument } = vi.hoisted(() => ({
  requestAssistantEdit: vi.fn(),
  streamAssistantDocument: vi.fn(),
}))

vi.mock('@halo-dev/richtext-editor', () => ({
  DOMSerializer: { fromSchema: vi.fn() },
}))

vi.mock('@/components/AiAssistantPanel.vue', () => ({
  default: {},
}))

vi.mock('@/api/assistant', () => ({
  fetchAssistantStatus: vi.fn(),
  requestAssistantEdit,
  getApiErrorMessage: (error: unknown) =>
    error instanceof Error ? error.message : '發生未預期的錯誤，請稍後再試。',
}))

vi.mock('@/api/stream', () => ({
  streamAssistantDocument,
}))

vi.mock('@/api/cover', () => ({
  coverPreviewUrl: vi.fn(),
  requestCoverGeneration: vi.fn(),
  uploadGeneratedCover: vi.fn(),
}))

vi.mock('@/editor/cover', () => ({
  readEditorCover: vi.fn(() => ''),
  updateEditorCover: vi.fn(() => true),
}))

function createController(): AiAssistantController {
  const editor = {
    getText: () => '現有文章內容'.repeat(20),
    getHTML: () => `<p>${'現有文章內容'.repeat(20)}</p>`,
    on: vi.fn(),
    off: vi.fn(),
    commands: { setContent: vi.fn() },
    view: {
      dom: {
        classList: { toggle: vi.fn() },
        closest: vi.fn(() => null),
      },
    },
    state: {
      selection: { empty: true, from: 0, to: 0 },
      doc: {},
    },
    schema: {},
  }

  const controller = new AiAssistantController(editor as never)
  controller.state.status = {
    enabled: true,
    configured: true,
    model: 'model',
    provider: 'AI Foundation',
    reason: '',
    allowFullDocumentEdit: true,
    maxDocumentChars: 30000,
    maxSelectionChars: 8000,
    coverEnabled: true,
    coverConfigured: true,
    coverModel: 'cover-model',
    coverReason: '',
    coverDefaultStyle: 'auto',
    coverDefaultAspectRatio: '16:9',
  } satisfies AssistantStatus
  return controller
}

afterEach(() => {
  requestAssistantEdit.mockReset()
  streamAssistantDocument.mockReset()
})

describe('AiAssistantController sendMessage', () => {
  it('shows loading state, prevents duplicate sends, and stores reasoning', async () => {
    const controller = createController()
    let resolveRequest: (value: AssistantChatResponse) => void = () => undefined
    requestAssistantEdit.mockImplementation(
      () =>
        new Promise<AssistantChatResponse>((resolve) => {
          resolveRequest = resolve
        })
    )

    controller.state.draft = '長度不夠，不夠詳細'
    const pending = controller.sendMessage()

    expect(controller.state.loading).toBe(true)
    expect(controller.state.messages).toHaveLength(1)

    controller.state.draft = '第二次送出'
    await controller.sendMessage()
    expect(requestAssistantEdit).toHaveBeenCalledTimes(1)
    expect(controller.state.messages).toHaveLength(1)

    resolveRequest({
      reply: '已補足內容。',
      action: 'none',
      replacementHtml: '',
      summary: '',
      model: 'model',
      reasoning: '先分析目前段落，再規劃補充內容。',
    })
    await pending

    expect(controller.state.loading).toBe(false)
    expect(controller.state.messages).toHaveLength(2)
    expect(controller.state.messages[1].reasoning).toBe('先分析目前段落，再規劃補充內容。')
  })

  it('edits a sent user message and removes its old reply before resending', async () => {
    const controller = createController()
    controller.state.messages = [
      { id: 'user-old', role: 'user', content: '腰提想一個', createdAt: 1 },
      { id: 'assistant-old', role: 'assistant', content: '已停止產生。', createdAt: 2 },
    ]
    requestAssistantEdit.mockResolvedValue({
      reply: '已整理標題。',
      action: 'none',
      replacementHtml: '',
      summary: '',
      model: 'model',
      reasoning: '先理解標題方向，再提出選項。',
    } satisfies AssistantChatResponse)

    controller.startEditingMessage('user-old')
    expect(controller.state.draft).toBe('腰提想一個')
    expect(controller.state.editingMessageId).toBe('user-old')

    controller.state.draft = '標題想一個'
    await controller.sendMessage()

    expect(requestAssistantEdit).toHaveBeenCalledTimes(1)
    const payload = requestAssistantEdit.mock.calls[0][0]
    expect(payload.instruction).toBe('標題想一個')
    expect(payload.history).toEqual([])
    expect(controller.state.editingMessageId).toBeNull()
    expect(controller.state.messages.map((message) => message.content)).toEqual([
      '標題想一個',
      '已整理標題。',
    ])
  })
})