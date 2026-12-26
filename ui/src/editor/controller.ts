import {
  DOMSerializer,
  type Editor,
} from '@halo-dev/richtext-editor'
import { createApp, h, reactive, type App } from 'vue'
import { fetchAssistantStatus, getApiErrorMessage, requestAssistantEdit } from '@/api/assistant'
import { streamAssistantDocument } from '@/api/stream'
import {
  coverPreviewUrl,
  requestCoverGeneration,
  uploadGeneratedCover,
} from '@/api/cover'
import AiAssistantPanel from '@/components/AiAssistantPanel.vue'
import { readEditorCover, updateEditorCover } from './cover'
import {
  normalizeCoverAspectRatio,
  normalizeCoverStyle,
  type AssistantChatRequest,
  type AssistantChatResponse,
  type AssistantState,
  type AssistantStatus,
  type AssistantTab,
  type CapturedSelection,
  type ChatMessage,
  type ChatTurn,
  type CoverAspectRatio,
  type CoverGenerateRequest,
  type CoverResult,
  type CoverStyle,
  type EditAction,
  type EditProposal,
  type EditScope,
} from './types'
import { countCharacters, htmlToPlainText, normalizeReplacementHtml } from '@/utils/html'

const AUTO_APPLY_STORAGE_KEY = 'halo:ai-editor:auto-apply'
const LIVE_WRITING_STORAGE_KEY = 'halo:ai-editor:live-writing'

let messageSequence = 0

function readAutoApplyPreference(): boolean {
  if (typeof window === 'undefined') {
    return false
  }
  try {
    return window.localStorage.getItem(AUTO_APPLY_STORAGE_KEY) === 'true'
  } catch {
    return false
  }
}

function readLiveWritingPreference(): boolean {
  if (typeof window === 'undefined') {
    return true
  }
  try {
    const stored = window.localStorage.getItem(LIVE_WRITING_STORAGE_KEY)
    return stored === null ? true : stored === 'true'
  } catch {
    return true
  }
}
function nextMessageId(): string {
  messageSequence += 1
  return `halo-ai-message-${Date.now()}-${messageSequence}`
}

function fallbackReasoning(scope: EditScope, action: EditAction, streaming = false): string {
  if (streaming) {
    return [
      '1. 理解指示並讀取文章上下文',
      '2. 規劃文章結構、語氣與段落順序',
      '3. 產生內容並即時寫入編輯器',
      '4. 檢查 HTML 格式與安全規則',
    ].join('\n')
  }
  const scopeLabel = scope === 'selection' ? '選取段落' : '整篇文章'
  const finalStep = action === 'none'
    ? '3. 整理觀察與建議，不修改文章'
    : '3. 規劃修改並檢查輸出格式與安全規則'
  return [
    `1. 理解你的指示與編輯範圍（${scopeLabel}）`,
    '2. 分析文章上下文、語氣與結構',
    finalStep,
  ].join('\n')
}
export class AiAssistantController {
  readonly state = reactive<AssistantState>({
    open: false,
    tab: 'edit',
    status: null,
    statusLoading: false,
    statusError: null,
    scope: 'document',
    selection: null,
    documentChars: 0,
    messages: [],
    loading: false,
    draft: '',
    editingMessageId: null,
    autoApply: readAutoApplyPreference(),
    liveWriting: readLiveWritingPreference(),
    liveChars: 0,
    liveStartedAt: null,
    error: null,
    toast: null,
    coverPrompt: '',
    coverStyle: 'auto',
    coverAspectRatio: '16:9',
    coverLoading: false,
    coverError: null,
    coverResult: null,
    coverApplying: false,
    currentCover: '',
  })

  private app: App | null = null
  private container: HTMLDivElement | null = null
  private abortController: AbortController | null = null
  private coverAbortController: AbortController | null = null
  private coverDefaultsInitialized = false
  private toastTimer: number | undefined
  private readonly handleSelectionUpdate = () => {
    this.captureSelection()
  }

  constructor(private readonly editor: Editor) {
    this.refreshDocumentChars()
    this.editor.on('selectionUpdate', this.handleSelectionUpdate)
  }

  mount(): void {
    if (this.container || typeof document === 'undefined') {
      return
    }
    this.container = document.createElement('div')
    this.container.className = 'halo-ai-editor-portal'
    document.body.appendChild(this.container)
    this.app = createApp({
      render: () => h(AiAssistantPanel, { controller: this }),
    })
    this.app.mount(this.container)
  }

  destroy(): void {
    this.abortController?.abort()
    this.abortController = null
    this.coverAbortController?.abort()
    this.coverAbortController = null
    this.editor.off('selectionUpdate', this.handleSelectionUpdate)
    if (this.toastTimer !== undefined) {
      window.clearTimeout(this.toastTimer)
      this.toastTimer = undefined
    }
    this.app?.unmount()
    this.app = null
    this.container?.remove()
    this.container = null
  }

  openPanel(): void {
    this.state.open = true
    this.captureSelection()
    this.refreshDocumentChars()
    this.refreshCurrentCover()
    void this.loadStatus(true)
  }

  openFromSelection(): void {
    this.state.tab = 'edit'
    this.captureSelection()
    if (this.state.selection) {
      this.state.scope = 'selection'
    }
    this.state.open = true
    this.refreshDocumentChars()
    this.refreshCurrentCover()
    void this.loadStatus(true)
  }

  toggle(): void {
    if (this.state.open) {
      this.close()
    } else {
      this.openPanel()
    }
  }

  close(): void {
    this.state.open = false
  }

  setScope(scope: EditScope): void {
    if (scope === 'selection' && !this.state.selection) {
      return
    }
    this.state.scope = scope
    this.state.error = null
  }

  setTab(tab: AssistantTab): void {
    this.state.tab = tab
    this.state.error = null
    this.state.coverError = null
    if (tab === 'cover') {
      this.refreshCurrentCover()
    }
    if (!this.state.status) {
      void this.loadStatus(true)
    }
  }

  refreshCurrentCover(): void {
    this.state.currentCover = readEditorCover(this.editor)
  }

  captureSelection(): void {
    this.refreshDocumentChars()
    const selection = this.editor.state.selection
    if (selection.empty || selection.from === selection.to) {
      return
    }

    const text = this.editor.state.doc.textBetween(selection.from, selection.to, '\n', '\n').trim()
    let html = ''
    try {
      const slice = this.editor.state.doc.slice(selection.from, selection.to)
      const fragment = DOMSerializer.fromSchema(this.editor.schema).serializeFragment(slice.content)
      const wrapper = document.createElement('div')
      wrapper.appendChild(fragment)
      html = wrapper.innerHTML
    } catch {
      html = ''
    }
    if (!text && !html) {
      return
    }

    const $from = this.editor.state.doc.resolve(selection.from)
    const $to = this.editor.state.doc.resolve(selection.to)
    const inline = $from.sameParent($to) && $from.parent.isTextblock
    this.state.selection = {
      from: selection.from,
      to: selection.to,
      text,
      html,
      inline,
    }
    this.state.scope = 'selection'
    this.state.error = null
  }

  async loadStatus(force = false): Promise<void> {
    if (this.state.statusLoading) {
      return
    }
    if (this.state.status && !force) {
      return
    }
    this.state.statusLoading = true
    this.state.statusError = null
    try {
      this.state.status = await fetchAssistantStatus()
      this.initializeCoverDefaults(this.state.status)
    } catch (error) {
      this.state.statusError = getApiErrorMessage(error)
    } finally {
      this.state.statusLoading = false
    }
  }

  startEditingMessage(messageId: string): void {
    if (this.state.loading) {
      return
    }
    const message = this.state.messages.find(
      (item) => item.id === messageId && item.role === 'user'
    )
    if (!message) {
      return
    }
    this.state.editingMessageId = messageId
    this.state.draft = message.content
    this.state.error = null
  }

  cancelEditingMessage(): void {
    this.state.editingMessageId = null
    this.state.draft = ''
  }
  async sendMessage(override?: string): Promise<void> {
    if (this.state.loading) {
      return
    }
    const instruction = (override ?? this.state.draft).trim()
    if (!instruction) {
      return
    }
    if (!this.state.status?.configured) {
      this.state.error = this.state.status?.reason || 'AI 編輯助手尚未就緒，請先完成 AI Foundation 與外掛設定。'
      return
    }

    const scope: EditScope = this.state.scope === 'selection' && this.state.selection ? 'selection' : 'document'
    this.state.scope = scope
    const selectionSnapshot = scope === 'selection' && this.state.selection ? { ...this.state.selection } : null
    const documentBeforeHtml = this.editor.getHTML()
    const documentText = htmlToPlainText(documentBeforeHtml)
    const streamDocument = scope === 'document' && this.shouldStreamDocument(instruction, documentText.length)
    if (override === undefined && this.state.editingMessageId) {
      const editIndex = this.state.messages.findIndex(
        (message) => message.id === this.state.editingMessageId
      )
      if (editIndex >= 0) {
        this.state.messages.splice(editIndex)
      }
    }
    this.state.editingMessageId = null
    const history: ChatTurn[] = this.state.messages
      .filter((message) => !message.isError)
      .slice(-8)
      .map((message) => ({ role: message.role, content: message.content }))

    const userMessage: ChatMessage = {
      id: nextMessageId(),
      role: 'user',
      content: instruction,
      createdAt: Date.now(),
    }
    this.state.messages.push(userMessage)
    this.state.draft = ''
    this.state.error = null
    this.state.liveChars = 0
    this.state.liveStartedAt = null
    if (streamDocument) {
      this.setStreamingVisual(true)
    }

    const abortController = new AbortController()
    this.abortController = abortController

    const payload: AssistantChatRequest = {
      instruction,
      scope,
      title: this.extractTitle(),
      documentHtml: scope === 'document' ? documentBeforeHtml : '',
      documentContext:
        scope === 'selection' ? Array.from(documentText).slice(0, 4000).join('') : '',
      selectionText: selectionSnapshot?.text ?? '',
      selectionHtml: selectionSnapshot?.html ?? '',
      selectionKind: selectionSnapshot ? (selectionSnapshot.inline ? 'inline' : 'blocks') : '',
      locale: this.detectLocale(),
      history,
    }

    this.state.loading = true
    try {
      if (streamDocument) {
        await this.streamDocumentEdit(payload, documentBeforeHtml, abortController)
        this.showToast('AI 已完成即時寫入，藍色標記已移除。')
      } else {
        const response = await requestAssistantEdit(payload, abortController.signal)
        const assistantMessage = this.createAssistantMessage(
          response,
          scope,
          selectionSnapshot,
          documentBeforeHtml
        )
        this.state.messages.push(assistantMessage)
        this.refreshDocumentChars()
        if (this.state.autoApply && assistantMessage.proposal) {
          this.applyProposal(assistantMessage)
        }
      }
    } catch (error) {
      if (streamDocument) {
        this.editor.commands.setContent(documentBeforeHtml || '<p></p>', {
          emitUpdate: true,
          preserveWhitespace: true,
        } as never)
        this.refreshDocumentChars()
      }
      if (abortController.signal.aborted) {
        this.state.messages.push({
          id: nextMessageId(),
          role: 'assistant',
          content: streamDocument
            ? '已停止即時寫入，已還原原本文章內容。'
            : '已停止產生。',
          createdAt: Date.now(),
        })
      } else {
        const message = getApiErrorMessage(error)
        this.state.error = message
        this.state.messages.push({
          id: nextMessageId(),
          role: 'assistant',
          content: message,
          createdAt: Date.now(),
          isError: true,
        })
      }
    } finally {
      if (this.abortController === abortController) {
        this.abortController = null
        this.state.loading = false
        this.setStreamingVisual(false)
        this.state.liveChars = 0
        this.state.liveStartedAt = null
      }
    }
  }

  private shouldStreamDocument(instruction: string, documentChars: number): boolean {
    if (documentChars === 0) {
      return true
    }
    if (!this.state.liveWriting) {
      return false
    }
    return /(寫|改|重寫|潤飾|精簡|擴充|修正|翻譯|調整|加入|刪除|移除|縮短|延長|整理|生成|起草|補|優化|排版|加上|改成|重構|rewrite|edit|revise|polish|improve|translate|add|remove|shorten|expand|draft|write|generate|fix|format|reorganize)/i.test(
      instruction
    )
  }
  private setStreamingVisual(active: boolean): void {
    if (typeof document !== 'undefined') {
      this.editor.view.dom.classList.toggle('halo-ai-streaming-active', active)
    }
  }

  private async streamDocumentEdit(
    payload: AssistantChatRequest,
    documentBeforeHtml: string,
    abortController: AbortController
  ): Promise<void> {
    const assistantMessage: ChatMessage = {
      id: nextMessageId(),
      role: 'assistant',
      content: '正在即時撰寫文章…',
      createdAt: Date.now(),
      reasoning: '',
      status: '正在理解指示並讀取文章上下文',
      reasoningStreaming: true,
    }
    this.state.messages.push(assistantMessage)
    this.state.liveStartedAt = Date.now()
    const originalText = htmlToPlainText(documentBeforeHtml)

    try {
      await streamAssistantDocument(payload, {
        onStatus: (event) => {
          if (!abortController.signal.aborted && event.message) {
            assistantMessage.status = event.message
          }
        },
        onReasoning: (event) => {
          if (abortController.signal.aborted) {
            return
          }
          assistantMessage.reasoning = event.reasoning
          assistantMessage.status = '模型正在思考與規劃修改'
          assistantMessage.reasoningStreaming = true
        },
        onSnapshot: (event) => {
          if (abortController.signal.aborted) {
            return
          }
          if (!this.state.liveStartedAt) {
            this.state.liveStartedAt = Date.now()
          }
          assistantMessage.status = '正在產生文章內容並即時寫入'
          assistantMessage.content = `AI 正在即時撰寫文章，目前已寫入 ${event.chars.toLocaleString()} 字。文章中藍色標記是這次正在產生的內容。`
          this.state.liveChars = event.chars
          this.editor.commands.setContent(event.html || '<p></p>', {
            emitUpdate: false,
            preserveWhitespace: true,
          } as never)
          this.refreshDocumentChars()
        },
        onDone: (event) => {
          const finalHtml = event.html || this.editor.getHTML()
          this.applyFinalStreamedHtml(finalHtml)
          assistantMessage.reasoning = event.reasoning
            || assistantMessage.reasoning
            || fallbackReasoning('document', 'replace_document', true)
          assistantMessage.status = '已完成'
          assistantMessage.reasoningStreaming = false
          assistantMessage.content = event.summary
            || (originalText
              ? `已透過即時串流完成文章修改，共 ${event.chars.toLocaleString()} 字。`
              : `已從零完成文章草稿，共 ${event.chars.toLocaleString()} 字。`)
          assistantMessage.proposal = {
            action: 'replace_document',
            replacementHtml: finalHtml,
            summary: originalText ? '即時改寫全文' : '從零起草完整文章',
            originalText,
            proposedText: htmlToPlainText(finalHtml),
            selectionSnapshot: null,
            documentBeforeHtml,
            applied: true,
            dismissed: false,
            undone: false,
            beforeApplyHtml: documentBeforeHtml,
            appliedDocumentHtml: finalHtml,
            applyError: null,
          }
          this.refreshDocumentChars()
          this.showToast('AI 已完成即時寫入。可按「復原」還原這次變更。')
        },
      }, abortController.signal)
    } catch (error) {
      assistantMessage.reasoningStreaming = false
      assistantMessage.status = abortController.signal.aborted ? '已停止' : '產生失敗'
      throw error
    }
  }

  private applyFinalStreamedHtml(html: string): void {
    if (!html.trim()) {
      return
    }
    this.editor.commands.setContent(html, {
      emitUpdate: true,
      preserveWhitespace: true,
    } as never)
    this.state.selection = null
    this.state.scope = 'document'
  }

  stop(): void {
    this.abortController?.abort()
  }

  async generateCover(): Promise<void> {
    if (this.state.coverLoading || this.state.coverApplying) {
      return
    }
    if (!this.state.status?.coverConfigured) {
      this.state.coverError =
        this.state.status?.coverReason || '封面圖生成尚未就緒，請先完成 AI Foundation 圖片模型設定。'
      return
    }

    const title = this.extractTitle(false)
    const documentText = this.editor.getText().trim()
    const instruction = this.state.coverPrompt.trim()
    if (!instruction && !title && !documentText) {
      this.state.coverError = '文章目前沒有標題或內容，請先填寫文章，或直接描述想生成的封面畫面。'
      return
    }

    const payload: CoverGenerateRequest = {
      instruction,
      title,
      excerpt: Array.from(documentText).slice(0, 4000).join(''),
      locale: this.detectLocale(),
      style: this.state.coverStyle,
      aspectRatio: this.state.coverAspectRatio,
    }

    this.state.coverLoading = true
    this.state.coverError = null
    const abortController = new AbortController()
    this.coverAbortController = abortController

    try {
      const response = await requestCoverGeneration(payload, abortController.signal)
      if (abortController.signal.aborted) {
        return
      }
      const previewUrl = coverPreviewUrl(response)
      if (!previewUrl) {
        throw new Error('AI 模型沒有回傳可用的圖片資料，請重新生成。')
      }
      const result: CoverResult = {
        ...response,
        previewUrl,
        createdAt: Date.now(),
        attachmentName: null,
        permalink: null,
        uploaded: false,
        applyError: null,
      }
      this.state.coverResult = result
    } catch (error) {
      if (abortController.signal.aborted) {
        this.state.coverError = '已停止產生封面圖。'
      } else {
        this.state.coverError = getApiErrorMessage(error)
      }
    } finally {
      if (this.coverAbortController === abortController) {
        this.coverAbortController = null
        this.state.coverLoading = false
      }
    }
  }

  stopCover(): void {
    this.coverAbortController?.abort()
  }

  async applyCover(): Promise<void> {
    const result = this.state.coverResult
    if (!result || this.state.coverApplying) {
      return
    }

    this.state.coverError = null
    if (result.permalink) {
      if (updateEditorCover(this.editor, result.permalink)) {
        this.state.currentCover = result.permalink
        result.applyError = null
        this.showToast('已套用為文章封面，儲存文章後生效。')
      } else {
        result.applyError = '找不到目前文章的封面欄位，請從文章封面設定選擇這張圖片。'
      }
      return
    }

    this.state.coverApplying = true
    result.applyError = null
    try {
      const attachment = await uploadGeneratedCover(result)
      const permalink = attachment.status?.permalink
      if (!permalink) {
        throw new Error('圖片已上傳，但 Halo 沒有回傳可用的圖片網址，請稍後再試。')
      }

      result.attachmentName = attachment.metadata.name
      result.permalink = permalink
      result.uploaded = true

      if (!updateEditorCover(this.editor, permalink)) {
        throw new Error('圖片已存入媒體庫，但找不到目前文章的封面欄位，請從文章封面設定選擇這張圖片。')
      }

      this.state.currentCover = permalink
      this.showToast('已套用為文章封面，儲存文章後生效。')
    } catch (error) {
      result.applyError = getApiErrorMessage(error)
    } finally {
      this.state.coverApplying = false
    }
  }

  private initializeCoverDefaults(status: AssistantStatus | null): void {
    if (!status || this.coverDefaultsInitialized) {
      return
    }
    this.state.coverStyle = normalizeCoverStyle(status.coverDefaultStyle)
    this.state.coverAspectRatio = normalizeCoverAspectRatio(status.coverDefaultAspectRatio)
    this.coverDefaultsInitialized = true
  }

  setLiveWriting(value: boolean): void {
    this.state.liveWriting = value
    try {
      window.localStorage.setItem(LIVE_WRITING_STORAGE_KEY, value ? 'true' : 'false')
    } catch {
      // In-memory preference remains available when storage is blocked.
    }
  }
  setAutoApply(value: boolean): void {
    this.state.autoApply = value
    try {
      window.localStorage.setItem(AUTO_APPLY_STORAGE_KEY, value ? 'true' : 'false')
    } catch {
      // Local storage can be unavailable in private browsing; the in-memory preference still works.
    }
  }

  applyProposal(message: ChatMessage): void {
    const proposal = message.proposal
    if (!proposal || proposal.applied || proposal.dismissed) {
      return
    }
    proposal.applyError = null

    try {
      if (proposal.action === 'replace_selection') {
        const snapshot = proposal.selectionSnapshot
        if (!snapshot) {
          throw new Error('找不到當初選取的範圍，請重新選取後再試。')
        }
        const docSize = this.editor.state.doc.content.size
        if (snapshot.from < 0 || snapshot.to > docSize || snapshot.from >= snapshot.to) {
          throw new Error('文章內容已變更，請重新選取要修改的段落。')
        }
        const currentText = this.editor.state.doc
          .textBetween(snapshot.from, snapshot.to, '\n', '\n')
          .trim()
        if (currentText !== snapshot.text.trim()) {
          throw new Error('選取範圍的內容已變更，請重新選取後再送出。')
        }

        const html = normalizeReplacementHtml(proposal.replacementHtml, snapshot.inline)
        proposal.beforeApplyHtml = this.editor.getHTML()
        const applied = this.editor
          .chain()
          .focus()
          .insertContentAt({ from: snapshot.from, to: snapshot.to }, html)
          .run()
        if (!applied) {
          throw new Error('編輯器無法套用這次修改，請再試一次。')
        }
        proposal.applied = true
        proposal.undone = false
        proposal.appliedDocumentHtml = this.editor.getHTML()
        this.state.selection = null
        this.state.scope = 'document'
        this.refreshDocumentChars()
        this.showToast('已套用 AI 修改，可用「復原」還原。')
      } else {
        if (
          proposal.documentBeforeHtml !== null &&
          this.editor.getHTML() !== proposal.documentBeforeHtml
        ) {
          throw new Error('文章在 AI 回覆期間已被修改，為避免覆蓋內容，請重新送出指示。')
        }
        proposal.beforeApplyHtml = this.editor.getHTML()
        this.editor.commands.setContent(proposal.replacementHtml, { emitUpdate: true })
        proposal.applied = true
        proposal.undone = false
        proposal.appliedDocumentHtml = this.editor.getHTML()
        this.state.selection = null
        this.state.scope = 'document'
        this.refreshDocumentChars()
        this.showToast('已套用全文修改，可用「復原」還原。')
      }
    } catch (error) {
      proposal.applyError = error instanceof Error ? error.message : '套用修改時發生錯誤，請再試一次。'
    }
  }

  undoProposal(message: ChatMessage): void {
    const proposal = message.proposal
    if (!proposal || !proposal.applied || proposal.undone || proposal.beforeApplyHtml === null) {
      return
    }
    if (
      proposal.appliedDocumentHtml !== null &&
      this.editor.getHTML() !== proposal.appliedDocumentHtml
    ) {
      proposal.applyError = '文章在套用後已有其他修改，為避免覆蓋內容，請使用編輯器的復原功能（Ctrl/⌘+Z）。'
      return
    }
    proposal.applyError = null
    this.editor.commands.setContent(proposal.beforeApplyHtml, { emitUpdate: true })
    proposal.undone = true
    proposal.applied = false
    proposal.appliedDocumentHtml = null
    this.state.selection = null
    this.state.scope = 'document'
    this.refreshDocumentChars()
    this.showToast('已復原修改。')
  }

  dismissProposal(message: ChatMessage): void {
    const proposal = message.proposal
    if (!proposal || proposal.applied) {
      return
    }
    proposal.dismissed = true
    proposal.applyError = null
  }

  showToast(message: string): void {
    this.state.toast = message
    if (this.toastTimer !== undefined) {
      window.clearTimeout(this.toastTimer)
    }
    this.toastTimer = window.setTimeout(() => {
      this.state.toast = null
      this.toastTimer = undefined
    }, 2800)
  }

  refreshDocumentChars(): void {
    this.state.documentChars = countCharacters(this.editor.getText().trim())
  }

  private createAssistantMessage(
    response: AssistantChatResponse,
    scope: EditScope,
    selectionSnapshot: CapturedSelection | null,
    documentBeforeHtml: string
  ): ChatMessage {
    let proposal: EditProposal | null = null
    let reply = response.reply

    if (response.action === 'replace_selection' && scope === 'selection' && selectionSnapshot) {
      const replacementHtml = normalizeReplacementHtml(
        response.replacementHtml,
        selectionSnapshot.inline
      )
      if (replacementHtml) {
        proposal = {
          action: 'replace_selection',
          replacementHtml,
          summary: response.summary || '已產生段落修改建議。',
          originalText: selectionSnapshot.text,
          proposedText: htmlToPlainText(replacementHtml) || selectionSnapshot.text,
          selectionSnapshot,
          documentBeforeHtml: null,
          applied: false,
          dismissed: false,
          undone: false,
          beforeApplyHtml: null,
          appliedDocumentHtml: null,
          applyError: null,
        }
      }
    } else if (response.action === 'replace_document' && scope === 'document') {
      if (response.replacementHtml.trim()) {
        proposal = {
          action: 'replace_document',
          replacementHtml: response.replacementHtml,
          summary: response.summary || '已產生全文修改建議。',
          originalText: htmlToPlainText(documentBeforeHtml),
          proposedText: htmlToPlainText(response.replacementHtml),
          selectionSnapshot: null,
          documentBeforeHtml,
          applied: false,
          dismissed: false,
          undone: false,
          beforeApplyHtml: null,
          appliedDocumentHtml: null,
          applyError: null,
        }
      }
    }

    if (!proposal && response.action !== 'none') {
      reply += '\n\n（AI 回傳的修改範圍與目前上下文不符，這次未建立可套用的變更。）'
    }

    return {
      id: nextMessageId(),
      role: 'assistant',
      content: reply,
      createdAt: Date.now(),
      reasoning: response.reasoning || fallbackReasoning(scope, response.action),
      status: '已完成',
      proposal,
    }
  }

  private extractTitle(fallback = true): string {
    const editorRoot = this.editor.view.dom.closest('.halo-rich-text-editor')
    const titleInput = editorRoot?.querySelector<HTMLInputElement>('.editor-main-extra input')
    const title = titleInput?.value?.trim()
    if (title) {
      return title
    }
    return fallback ? document.title || '未命名文章' : ''
  }

  private detectLocale(): string {
    return document.documentElement.lang || navigator.language || 'zh-TW'
  }
}
















