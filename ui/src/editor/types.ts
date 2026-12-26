export type EditScope = 'selection' | 'document'

export type EditAction = 'none' | 'replace_selection' | 'replace_document'

export type AssistantTab = 'edit' | 'cover'

export type CoverStyle = 'auto' | 'editorial' | 'minimal' | 'illustration' | 'photography' | 'tech'

export type CoverAspectRatio = '16:9' | '4:3' | '1:1' | '3:4' | '21:9'

export const COVER_STYLES: CoverStyle[] = [
  'auto',
  'editorial',
  'minimal',
  'illustration',
  'photography',
  'tech',
]

export const COVER_ASPECT_RATIOS: CoverAspectRatio[] = ['16:9', '4:3', '1:1', '3:4', '21:9']

export function normalizeCoverStyle(value: string | null | undefined): CoverStyle {
  return COVER_STYLES.includes(value as CoverStyle) ? (value as CoverStyle) : 'auto'
}

export function normalizeCoverAspectRatio(value: string | null | undefined): CoverAspectRatio {
  return COVER_ASPECT_RATIOS.includes(value as CoverAspectRatio)
    ? (value as CoverAspectRatio)
    : '16:9'
}

export interface AssistantStatus {
  enabled: boolean
  configured: boolean
  model: string
  provider: string
  reason: string
  allowFullDocumentEdit: boolean
  maxDocumentChars: number
  maxSelectionChars: number
  coverEnabled: boolean
  coverConfigured: boolean
  coverModel: string
  coverReason: string
  coverDefaultStyle: string
  coverDefaultAspectRatio: string
}

export interface ChatTurn {
  role: 'user' | 'assistant'
  content: string
}

export interface AssistantChatRequest {
  instruction: string
  scope: EditScope
  title: string
  documentHtml: string
  documentContext: string
  selectionText: string
  selectionHtml: string
  selectionKind: 'inline' | 'blocks' | ''
  locale: string
  history: ChatTurn[]
}

export interface AssistantStreamEvent {
  type: 'status' | 'reasoning' | 'snapshot' | 'done' | 'error'
  html: string
  chars: number
  message: string
  model: string
  summary: string
  reasoning: string
}
export interface AssistantChatResponse {
  reply: string
  action: EditAction
  replacementHtml: string
  summary: string
  model: string
  reasoning: string
}

export interface CapturedSelection {
  from: number
  to: number
  text: string
  html: string
  inline: boolean
}

export interface EditProposal {
  action: Exclude<EditAction, 'none'>
  replacementHtml: string
  summary: string
  originalText: string
  proposedText: string
  selectionSnapshot: CapturedSelection | null
  documentBeforeHtml: string | null
  applied: boolean
  dismissed: boolean
  undone: boolean
  beforeApplyHtml: string | null
  appliedDocumentHtml: string | null
  applyError: string | null
}

export interface ChatMessage {
  id: string
  role: 'user' | 'assistant'
  content: string
  createdAt: number
  isError?: boolean
  reasoning?: string
  status?: string
  reasoningStreaming?: boolean
  proposal?: EditProposal | null
}

export interface CoverGenerateRequest {
  instruction: string
  title: string
  excerpt: string
  locale: string
  style: CoverStyle
  aspectRatio: CoverAspectRatio
}

export interface CoverGenerationResponse {
  model: string
  mediaType: string
  filename: string
  base64: string
  url: string
  prompt: string
  style: string
  aspectRatio: string
  warnings: string[]
}

export interface CoverResult extends CoverGenerationResponse {
  previewUrl: string
  createdAt: number
  attachmentName: string | null
  permalink: string | null
  uploaded: boolean
  applyError: string | null
}

export interface AssistantState {
  open: boolean
  tab: AssistantTab
  status: AssistantStatus | null
  statusLoading: boolean
  statusError: string | null
  scope: EditScope
  selection: CapturedSelection | null
  documentChars: number
  messages: ChatMessage[]
  loading: boolean
  draft: string
  editingMessageId: string | null
  autoApply: boolean
  liveWriting: boolean
  liveChars: number
  liveStartedAt: number | null
  error: string | null
  toast: string | null
  coverPrompt: string
  coverStyle: CoverStyle
  coverAspectRatio: CoverAspectRatio
  coverLoading: boolean
  coverError: string | null
  coverResult: CoverResult | null
  coverApplying: boolean
  currentCover: string
}

