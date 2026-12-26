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

afterEach(() => {
  requestAssistantEdit.mockReset()
  streamAssistantDocument.mockReset()
})

describe('AiAssistantController sendMessage', () => {
  it('shows loading state, prevents duplicate sends, and stores reasoning', async () => {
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
})