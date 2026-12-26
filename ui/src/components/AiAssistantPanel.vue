<style>
/* Live writing is applied directly to the Tiptap root, so this rule cannot be scoped. */
.halo-ai-streaming-active {
  position: relative;
}

.halo-ai-streaming-active::after {
  position: absolute;
  top: 8px;
  right: 10px;
  z-index: 5;
  content: "AI 正在即時寫入";
  padding: 3px 8px;
  border-radius: 999px;
  background: rgba(85, 82, 232, 0.92);
  color: #ffffff;
  font: 700 10px/1.5 Inter, "Noto Sans TC", sans-serif;
  box-shadow: 0 4px 12px rgba(79, 70, 229, 0.25);
  pointer-events: none;
}

.halo-ai-streaming-active .ProseMirror > *:last-child {
  border-radius: 3px;
  box-shadow: 2px 0 0 #655cf2;
  background: linear-gradient(90deg, rgba(101, 92, 242, 0.08), transparent 72%);
  transition: background 160ms ease, box-shadow 160ms ease;
}
</style><script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import type { AiAssistantController } from '@/editor/controller'
import {
  COVER_ASPECT_RATIOS,
  COVER_STYLES,
  type AssistantTab,
  type ChatMessage,
  type CoverAspectRatio,
  type CoverStyle,
  type EditScope,
} from '@/editor/types'
import { countCharacters, htmlToPlainText, shorten } from '@/utils/html'
import {
  AlertCircleIcon,
  ArrowUpIcon,
  CheckIcon,
  ChevronDownIcon,
  CloseIcon,
  DocumentIcon,
  ImageIcon,
  RefreshIcon,
  SparklesIcon,
  StopIcon,
  TextSelectIcon,
  UndoIcon,
  WandIcon,
} from './icons'

const props = defineProps<{
  controller: AiAssistantController
}>()

const state = props.controller.state
const composerRef = ref<HTMLTextAreaElement | null>(null)
const messagesRef = ref<HTMLElement | null>(null)
const coverResultRef = ref<HTMLElement | null>(null)
const expandedPreviews = reactive<Record<string, boolean>>({})
const elapsedSeconds = ref(0)
let elapsedTimer: number | undefined

type QuickAction = {
  id: string
  label: string
  description: string
  icon: typeof WandIcon
  prompt: (scope: EditScope) => string
}

const quickActions: QuickAction[] = [
  {
    id: 'polish',
    label: '潤飾文句',
    description: '更自然、更流暢',
    icon: WandIcon,
    prompt: (scope) =>
      scope === 'selection'
        ? '請潤飾我選取的段落，使語句更自然流暢、邏輯更清楚，保留原意與語氣，直接回傳修改後的段落。'
        : '請潤飾整篇文章，使語句更自然流暢、段落銜接更順，保留原意、事實與重點，直接回傳完整修改後的文章。',
  },
  {
    id: 'shorten',
    label: '精簡內容',
    description: '去除冗詞與重複',
    icon: TextSelectIcon,
    prompt: (scope) =>
      scope === 'selection'
        ? '請精簡我選取的段落，刪除重複與冗詞，保留關鍵資訊與原意，直接回傳修改後的段落。'
        : '請精簡整篇文章，刪除重複與冗詞，保留關鍵資訊、事實與原意，直接回傳完整修改後的文章。',
  },
  {
    id: 'expand',
    label: '擴充內容',
    description: '補上例子與解釋',
    icon: SparklesIcon,
    prompt: (scope) =>
      scope === 'selection'
        ? '請擴充我選取的段落，補上具體例子、解釋或轉折，使內容更完整，但不要捏造事實、數據或引用，直接回傳修改後的段落。'
        : '請擴充整篇文章，在重點段落補上具體例子、解釋或轉折，使內容更完整，但不要捏造事實、數據或引用，直接回傳完整修改後的文章。',
  },
  {
    id: 'proofread',
    label: '修正錯字',
    description: '標點、錯字與語病',
    icon: CheckIcon,
    prompt: (scope) =>
      scope === 'selection'
        ? '請修正我選取段落中的錯別字、標點與語病，只做必要修改，不要改變語氣或加入新內容，直接回傳修正後的段落。'
        : '請修正整篇文章中的錯別字、標點與語病，只做必要修改，不要改變語氣或加入新內容，直接回傳完整修正後的文章。',
  },
  {
    id: 'tone',
    label: '調整語氣',
    description: '更專業且有親和力',
    icon: RefreshIcon,
    prompt: (scope) =>
      scope === 'selection'
        ? '請把我選取的段落改寫成更專業、克制且有親和力的部落格語氣，保留原意與段落結構，直接回傳修改後的段落。'
        : '請把整篇文章改寫成更專業、克制且有親和力的部落格語氣，保留原意、事實與段落結構，直接回傳完整修改後的文章。',
  },
  {
    id: 'cta',
    label: '加入 CTA',
    description: '自然引導讀者互動',
    icon: DocumentIcon,
    prompt: (scope) =>
      scope === 'selection'
        ? '請在我選取的段落末尾加入一段自然、不誇大的行動呼籲（CTA），引導讀者留言或分享，不要捏造事實，直接回傳修改後的段落。'
        : '請在整篇文章末尾加入一段自然、不誇大的行動呼籲（CTA），引導讀者留言或分享，不要捏造事實，直接回傳完整修改後的文章。',
  },
]

const isSelectionScope = computed(() => state.scope === 'selection' && !!state.selection)
const statusConfigured = computed(() => !!state.status?.configured)
const coverConfigured = computed(() => !!state.status?.coverConfigured)
const coverStyleOptions: Array<{ value: CoverStyle; label: string; hint: string }> = [
  { value: 'auto', label: '自動判斷', hint: '依文章主題決定視覺風格' },
  { value: 'editorial', label: '編輯雜誌', hint: '克制、有層次的雜誌感' },
  { value: 'minimal', label: '極簡留白', hint: '乾淨構圖與大量留白' },
  { value: 'illustration', label: '精緻插畫', hint: '有敘事感的數位插畫' },
  { value: 'photography', label: '寫實攝影', hint: '自然光與電影感色彩' },
  { value: 'tech', label: '現代科技', hint: '精準幾何與抽象數位元素' },
]
const coverAspectOptions: Array<{ value: CoverAspectRatio; label: string }> = [
  { value: '16:9', label: '16:9 寬幅' },
  { value: '4:3', label: '4:3 經典' },
  { value: '1:1', label: '1:1 方形' },
  { value: '3:4', label: '3:4 直幅' },
  { value: '21:9', label: '21:9 超寬' },
]
const coverStyleLabel = computed(() => {
  const style = state.coverResult?.style || state.coverStyle
  return coverStyleOptions.find((option) => option.value === style)?.label || style
})
const showSetup = computed(
  () => !state.statusLoading && !state.statusError && !!state.status && !state.status.configured
)
const showCoverSetup = computed(
  () =>
    !state.statusLoading &&
    !state.statusError &&
    !!state.status &&
    state.status.coverEnabled &&
    !state.status.coverConfigured
)
const showWelcome = computed(
  () => statusConfigured.value && state.messages.length === 0 && !state.loading
)
const canSend = computed(() => statusConfigured.value && !state.loading && !!state.draft.trim())
const showLiveWriting = computed(() => state.tab === 'edit' && state.scope === 'document' && state.liveWriting)
const liveWriteLabel = computed(() => state.liveChars > 0 ? `已寫入 ${state.liveChars.toLocaleString()} 字` : '準備寫入文章…')
const isLiveStreaming = computed(() => state.liveStartedAt !== null)
const selectionPreview = computed(() => {
  if (!state.selection) {
    return '';
  }
  return shorten(state.selection.text || htmlToPlainText(state.selection.html) || '（選取範圍沒有文字）', 150)
})
const selectionCountLabel = computed(() => {
  if (!state.selection) {
    return '尚未選取'
  }
  return state.selection.text ? `已選取 ${countCharacters(state.selection.text)} 字` : '已選取內容'
})
const statusText = computed(() => {
  if (state.statusLoading) {
    return '檢查設定中'
  }
  if (state.statusError && !state.status) {
    return '無法取得狀態'
  }
  if (state.statusError) {
    return '設定檢查失敗'
  }
  if (!state.status) {
    return '尚未檢查'
  }
  return state.status.configured ? '已就緒' : '需要設定'
})
const modelLabel = computed(() =>
  state.tab === 'cover' ? state.status?.coverModel || '尚未設定圖片模型' : state.status?.model || '尚未設定模型'
)
const documentCountLabel = computed(() => `${state.documentChars.toLocaleString()} 字`)
const visibleError = computed(() =>
  state.tab === 'cover' ? state.coverError : state.error || state.statusError
)
const tabStatusText = computed(() => {
  if (state.statusLoading) {
    return '檢查設定中'
  }
  if (state.tab === 'cover') {
    if (!state.status) {
      return state.statusError ? '無法取得狀態' : '尚未檢查'
    }
    if (!state.status.coverEnabled) {
      return '封面生成已停用'
    }
    return coverConfigured.value ? '封面模型已就緒' : '需要圖片模型'
  }
  return statusText.value
})

watch(
  () => state.open,
  async (open) => {
    if (open) {
      await nextTick()
      composerRef.value?.focus()
      scrollToBottom()
    }
  }
)

watch(
  () => state.coverResult?.createdAt,
  async (createdAt) => {
    if (!createdAt) {
      return
    }
    await nextTick()
    const result = coverResultRef.value
    if (result && typeof result.scrollIntoView === 'function') {
      result.scrollIntoView({ block: 'start', behavior: 'smooth' })
    }
  }
)

watch(
  () => [state.messages.length, state.loading] as const,
  async () => {
    await nextTick()
    scrollToBottom()
  }
)

watch(
  () => state.draft,
  () => {
    void nextTick(autoResize)
  }
)

watch(
  () => state.loading,
  (loading) => {
    if (elapsedTimer !== undefined) {
      window.clearInterval(elapsedTimer)
      elapsedTimer = undefined
    }
    if (loading) {
      elapsedSeconds.value = 0
      elapsedTimer = window.setInterval(() => {
        elapsedSeconds.value += 1
      }, 1000)
    }
  }
)

onMounted(() => {
  if (state.open) {
    void nextTick(() => {
      composerRef.value?.focus()
      scrollToBottom()
    })
  }
})

onBeforeUnmount(() => {
  if (elapsedTimer !== undefined) {
    window.clearInterval(elapsedTimer)
  }
})

function scrollToBottom(): void {
  const element = messagesRef.value
  if (element) {
    element.scrollTop = element.scrollHeight
  }
}

function autoResize(): void {
  const element = composerRef.value
  if (!element) {
    return
  }
  element.style.height = 'auto'
  element.style.height = `${Math.min(element.scrollHeight, 136)}px`
}

async function submit(): Promise<void> {
  if (!canSend.value) {
    return
  }
  await props.controller.sendMessage()
  await nextTick()
  autoResize()
  composerRef.value?.focus()
}

async function editMessage(message: ChatMessage): Promise<void> {
  if (state.loading) {
    return
  }
  props.controller.startEditingMessage(message.id)
  await nextTick()
  autoResize()
  composerRef.value?.focus()
}

function cancelEditMessage(): void {
  props.controller.cancelEditingMessage()
  void nextTick(() => {
    autoResize()
    composerRef.value?.focus()
  })
}
function onComposerKeydown(event: KeyboardEvent): void {
  if (event.key === 'Enter' && !event.shiftKey && !event.isComposing) {
    event.preventDefault()
    void submit()
  }
}

function selectScope(scope: EditScope): void {
  props.controller.setScope(scope)
  void nextTick(() => composerRef.value?.focus())
}

function useQuickAction(action: QuickAction): void {
  if (!statusConfigured.value || state.loading) {
    return
  }
  const scope: EditScope = isSelectionScope.value ? 'selection' : 'document'
  void props.controller.sendMessage(action.prompt(scope))
}

function retryStatus(): void {
  void props.controller.loadStatus(true)
}

function stop(): void {
  props.controller.stop()
}

function close(): void {
  props.controller.close()
}

function clearErrors(): void {
  state.error = null
  state.statusError = null
  state.coverError = null
}

function selectTab(tab: AssistantTab): void {
  props.controller.setTab(tab)
}

function useCoverStyle(style: CoverStyle): void {
  state.coverStyle = style
}

function useCoverAspect(ratio: CoverAspectRatio): void {
  state.coverAspectRatio = ratio
}

function setLiveWriting(value: boolean): void {
  props.controller.setLiveWriting(value)
}
function generateCover(): void {
  void props.controller.generateCover()
}

function stopCover(): void {
  props.controller.stopCover()
}

function applyCover(): void {
  void props.controller.applyCover()
}

function applyProposal(message: ChatMessage): void {
  props.controller.applyProposal(message)
}

function undoProposal(message: ChatMessage): void {
  props.controller.undoProposal(message)
}

function dismissProposal(message: ChatMessage): void {
  props.controller.dismissProposal(message)
}

function previewKey(messageId: string, side: 'before' | 'after'): string {
  return `${messageId}-${side}`
}

function canExpand(text: string): boolean {
  return countCharacters(text) > 360
}

function previewText(text: string, key: string): string {
  if (!text) {
    return '（空白）'
  }
  return expandedPreviews[key] ? text : shorten(text, 360)
}

function togglePreview(key: string): void {
  expandedPreviews[key] = !expandedPreviews[key]
}

function formatTime(timestamp: number): string {
  try {
    return new Intl.DateTimeFormat(undefined, {
      hour: '2-digit',
      minute: '2-digit',
    }).format(timestamp)
  } catch {
    return ''
  }
}
</script>

<template>
  <div class="halo-ai-root">
    <button
      v-if="!state.open"
      class="halo-ai-launcher"
      type="button"
      aria-label="開啟 AI 編輯助手"
      @click="controller.openPanel()"
    >
      <span class="halo-ai-launcher-icon"><SparklesIcon /></span>
      <span class="halo-ai-launcher-label">AI 編輯助手</span>
    </button>

    <div
      v-if="state.open"
      class="halo-ai-backdrop"
      aria-hidden="true"
      @click="close"
    ></div>

    <aside
      v-if="state.open"
      class="halo-ai-panel"
      role="dialog"
      aria-label="Halo AI 編輯助手"
      @keydown.esc.stop="close"
    >
      <header class="halo-ai-header">
        <div class="halo-ai-brand">
          <span class="halo-ai-brand-mark"><SparklesIcon /></span>
          <div class="halo-ai-brand-copy">
            <div class="halo-ai-title-row">
              <h2>AI 編輯助手</h2>
              <span class="halo-ai-beta">BETA</span>
            </div>
            <div
              class="halo-ai-status"
              :class="{
                ready: state.status?.configured,
                warning: state.status && !state.status.configured,
                failed: !!state.statusError,
              }"
            >
              <span class="halo-ai-status-dot"></span>
              <span>{{ tabStatusText }}</span>
              <span v-if="state.tab === 'cover' ? state.status?.coverConfigured : state.status?.configured" class="halo-ai-status-model">
                {{ modelLabel }}
              </span>
            </div>
          </div>
        </div>
        <button
          class="halo-ai-icon-button"
          type="button"
          aria-label="關閉 AI 編輯助手"
          title="關閉"
          @click="close"
        >
          <CloseIcon />
        </button>
      </header>

      <nav class="halo-ai-main-tabs" aria-label="AI 功能">
        <button
          class="halo-ai-main-tab"
          :class="{ active: state.tab === 'edit' }"
          type="button"
          :aria-selected="state.tab === 'edit'"
          role="tab"
          @click="selectTab('edit')"
        >
          <WandIcon />
          <span>編輯文章</span>
        </button>
        <button
          class="halo-ai-main-tab"
          :class="{ active: state.tab === 'cover' }"
          type="button"
          :aria-selected="state.tab === 'cover'"
          role="tab"
          @click="selectTab('cover')"
        >
          <ImageIcon />
          <span>生成封面</span>
        </button>
      </nav>

      <section v-if="state.tab === 'edit'" class="halo-ai-context" aria-label="編輯範圍">
        <div class="halo-ai-segmented" role="tablist" aria-label="編輯範圍">
          <button
            class="halo-ai-segment"
            :class="{ active: isSelectionScope }"
            type="button"
            role="tab"
            :disabled="!state.selection"
            :aria-selected="isSelectionScope"
            @click="selectScope('selection')"
          >
            <TextSelectIcon />
            <span>選取段落</span>
          </button>
          <button
            class="halo-ai-segment"
            :class="{ active: !isSelectionScope }"
            type="button"
            role="tab"
            :aria-selected="!isSelectionScope"
            @click="selectScope('document')"
          >
            <DocumentIcon />
            <span>整篇文章</span>
          </button>
        </div>

        <div v-if="isSelectionScope && state.selection" class="halo-ai-selection-card">
          <div class="halo-ai-selection-head">
            <span class="halo-ai-chip">
              <TextSelectIcon />
              {{ selectionCountLabel }}
            </span>
            <span class="halo-ai-selection-kind">
              {{ state.selection.inline ? '行內片段' : '跨段落區塊' }}
            </span>
          </div>
          <p class="halo-ai-selection-preview">{{ selectionPreview }}</p>
          <p class="halo-ai-context-hint">在文章中重新選取文字，即可更新 AI 要處理的範圍。</p>
        </div>
        <div v-else class="halo-ai-document-context">
          <span class="halo-ai-chip"><DocumentIcon /> 整篇文章</span>
          <span class="halo-ai-context-meta">{{ documentCountLabel }}</span>
          <span v-if="state.documentChars === 0" class="halo-ai-context-hint">空白文章可直接請 AI 從零起草</span>
          <span
            v-if="state.status && !state.status.allowFullDocumentEdit"
            class="halo-ai-context-warning"
          >
            管理員已停用全文修改
          </span>
        </div>
      </section>

      <section v-if="state.statusLoading && !state.status" class="halo-ai-state">
        <div class="halo-ai-state-icon spinning"><RefreshIcon /></div>
        <h3>正在檢查 AI 設定</h3>
        <p>確認外掛設定與伺服器連線中…</p>
      </section>

      <section v-else-if="state.statusError && !state.status" class="halo-ai-state">
        <div class="halo-ai-state-icon error"><AlertCircleIcon /></div>
        <h3>無法取得 AI 狀態</h3>
        <p>{{ state.statusError }}</p>
        <button class="halo-ai-button secondary" type="button" @click="retryStatus">
          <RefreshIcon />
          重新檢查
        </button>
      </section>

      <section v-else-if="showSetup && state.tab === 'edit'" class="halo-ai-state setup">
        <div class="halo-ai-state-icon"><WandIcon /></div>
        <h3>先完成 AI Foundation 設定</h3>
        <p>{{ state.status?.reason || 'AI Foundation 尚未就緒。' }}</p>
        <ol class="halo-ai-setup-steps">
          <li>前往 Halo 控制台 → 外掛 → <strong>AI Foundation</strong>，新增供應商與語言模型。</li>
          <li>回到 <strong>Halo AI 編輯助手</strong> → 設定，選擇要使用的語言模型；留空則使用 AI Foundation 預設模型。</li>
          <li>儲存後回到這裡，點擊「重新檢查」。</li>
        </ol>
        <button class="halo-ai-button primary" type="button" @click="retryStatus">
          <RefreshIcon />
          重新檢查
        </button>
        <p class="halo-ai-fineprint">供應商 API Key 與模型設定由 Halo AI Foundation 集中管理，本外掛不會直接儲存 API Key。</p>
      </section>

      <template v-else-if="state.tab === 'cover'">
        <div class="halo-ai-cover">
          <section v-if="showCoverSetup" class="halo-ai-state cover-setup">
            <div class="halo-ai-state-icon"><ImageIcon /></div>
            <h3>先設定圖片生成模型</h3>
            <p>{{ state.status?.coverReason || 'AI Foundation 尚未設定可用的圖片生成模型。' }}</p>
            <ol class="halo-ai-setup-steps">
              <li>前往 Halo 控制台 → 外掛 → <strong>AI Foundation</strong>。</li>
              <li>新增支援<strong>圖片生成</strong>的模型，或設定 AI Foundation 的預設圖片模型。</li>
              <li>回到 <strong>Halo AI 編輯助手</strong> → 設定 → 封面圖生成，選擇模型或留空使用預設模型。</li>
            </ol>
            <button class="halo-ai-button primary" type="button" @click="retryStatus">
              <RefreshIcon />
              重新檢查
            </button>
          </section>

          <section v-else-if="state.status && !state.status.coverEnabled" class="halo-ai-state cover-setup">
            <div class="halo-ai-state-icon"><ImageIcon /></div>
            <h3>封面圖生成已停用</h3>
            <p>管理員已在外掛設定中關閉封面圖生成。你仍可使用「編輯文章」分頁的 AI 編輯功能。</p>
            <button class="halo-ai-button secondary" type="button" @click="selectTab('edit')">
              <WandIcon />
              回到文章編輯
            </button>
          </section>

          <template v-else>
            <div class="halo-ai-cover-scroll">
              <div v-if="state.currentCover" class="halo-ai-current-cover">
                <div class="halo-ai-cover-section-head">
                  <span>目前封面</span>
                  <small>文章目前的封面；新圖要按下方「套用」才會取代</small>
                </div>
                <img :src="state.currentCover" alt="目前文章封面" />
              </div>

              <div class="halo-ai-cover-section">
                <div class="halo-ai-cover-section-head">
                  <span>想要的畫面</span>
                  <small>可留空，AI 會依標題與內文構思</small>
                </div>
                <textarea
                  v-model="state.coverPrompt"
                  class="halo-ai-cover-prompt"
                  rows="3"
                  maxlength="1000"
                  placeholder="例如：清晨桌面上的一杯手沖咖啡、柔和自然光、留白構圖、帶有平靜專注的氛圍…"
                  :disabled="state.coverLoading || state.coverApplying"
                ></textarea>
              </div>

              <div class="halo-ai-cover-section">
                <div class="halo-ai-cover-section-head">
                  <span>視覺風格</span>
                </div>
                <div class="halo-ai-cover-options style-options">
                  <button
                    v-for="option in coverStyleOptions"
                    :key="option.value"
                    class="halo-ai-cover-option"
                    :class="{ active: state.coverStyle === option.value }"
                    type="button"
                    :title="option.hint"
                    @click="useCoverStyle(option.value)"
                  >
                    {{ option.label }}
                  </button>
                </div>
              </div>

              <div class="halo-ai-cover-section">
                <div class="halo-ai-cover-section-head">
                  <span>圖片比例</span>
                  <small>文章封面建議使用 16:9</small>
                </div>
                <div class="halo-ai-cover-options">
                  <button
                    v-for="option in coverAspectOptions"
                    :key="option.value"
                    class="halo-ai-cover-option"
                    :class="{ active: state.coverAspectRatio === option.value }"
                    type="button"
                    @click="useCoverAspect(option.value)"
                  >
                    {{ option.label }}
                  </button>
                </div>
              </div>

              <button
                class="halo-ai-cover-generate"
                type="button"
                :disabled="state.coverLoading || state.coverApplying"
                @click="generateCover"
              >
                <RefreshIcon v-if="state.coverLoading" class="spinning" />
                <ImageIcon v-else />
                {{ state.coverLoading ? '正在生成封面圖…' : state.coverResult ? '重新生成封面' : '生成封面圖' }}
              </button>

              <div v-if="state.coverLoading" class="halo-ai-cover-loading">
                <div class="halo-ai-cover-loading-visual">
                  <span></span><span></span><span></span>
                </div>
                <div>
                  <strong>AI 正在繪製封面</strong>
                  <p>圖片模型通常需要數十秒，請保持此頁面開啟。</p>
                </div>
                <button class="halo-ai-button ghost small" type="button" @click="stopCover">
                  <StopIcon />
                  停止
                </button>
              </div>

              <div v-if="state.coverResult" ref="coverResultRef" class="halo-ai-cover-result">
                <div class="halo-ai-cover-section-head">
                  <span>這次的封面</span>
                  <small>{{ coverStyleLabel }} · {{ state.coverResult.model }} · {{ state.coverResult.aspectRatio }}</small>
                </div>
                <div class="halo-ai-cover-preview">
                  <img :src="state.coverResult.previewUrl" :alt="`AI 生成封面：${state.coverPrompt || '文章封面'}`" />
                </div>

                <details class="halo-ai-cover-prompt-details">
                  <summary>查看本次送出的風格與提示詞</summary>
                  <p>已送出風格：{{ coverStyleLabel }}（{{ state.coverResult.style }}）</p>
                  <pre>{{ state.coverResult.prompt }}</pre>
                </details>
                <div v-if="state.coverResult.warnings.length" class="halo-ai-cover-warnings">
                  <p v-for="warning in state.coverResult.warnings" :key="warning">
                    <AlertCircleIcon />
                    {{ warning }}
                  </p>
                </div>

                <p v-if="state.coverResult.applyError" class="halo-ai-cover-apply-error">
                  <AlertCircleIcon />
                  {{ state.coverResult.applyError }}
                </p>

                <div v-if="state.coverResult.permalink" class="halo-ai-cover-applied">
                  <CheckIcon />
                  {{ state.coverResult.uploaded ? '已存入媒體庫並套用為文章封面' : '已套用為文章封面' }}
                </div>

                <button
                  class="halo-ai-cover-apply"
                  type="button"
                  :disabled="state.coverApplying"
                  @click="applyCover"
                >
                  <RefreshIcon v-if="state.coverApplying" class="spinning" />
                  <CheckIcon v-else />
                  {{
                    state.coverApplying
                      ? '正在存入媒體庫…'
                      : state.coverResult.permalink
                        ? '再次套用這張封面'
                        : '套用為文章封面'
                  }}
                </button>
                <p class="halo-ai-cover-footnote">
                  套用時會先將圖片存入 Halo 媒體庫，再更新目前文章的封面欄位；最後請按文章頁右上角的「儲存」。
                </p>
              </div>
            </div>
          </template>
        </div>
      </template>

      <template v-else>
        <div ref="messagesRef" class="halo-ai-messages" aria-live="polite">
          <div v-if="showWelcome" class="halo-ai-welcome">
            <div class="halo-ai-welcome-mark"><SparklesIcon /></div>
            <h3>一起把文章變得更好</h3>
            <p>
              告訴我你想怎麼修改。你可以直接處理整篇文章，也可以在文章中選取一段文字，再從浮動選單點「問 AI」。
            </p>
            <div class="halo-ai-quick-grid">
              <button
                v-for="action in quickActions"
                :key="action.id"
                class="halo-ai-quick-card"
                type="button"
                @click="useQuickAction(action)"
              >
                <span class="halo-ai-quick-icon"><component :is="action.icon" /></span>
                <span class="halo-ai-quick-copy">
                  <strong>{{ action.label }}</strong>
                  <small>{{ action.description }}</small>
                </span>
              </button>
            </div>
            <div class="halo-ai-tip">
              <span>提示</span>
              你也可以問我「這段的優點和問題是什麼？」——只想討論時，我不會擅自修改文章。
            </div>
          </div>

          <template v-for="message in state.messages" :key="message.id">
            <div v-if="message.role === 'user'" class="halo-ai-message user">
              <div class="halo-ai-bubble user">
                <p>{{ message.content }}</p>
                <div class="halo-ai-user-actions">
                  <time>{{ formatTime(message.createdAt) }}</time>
                  <button
                    v-if="!state.loading"
                    class="halo-ai-edit-message"
                    type="button"
                    @click="editMessage(message)"
                  >
                    編輯
                  </button>
                </div>
              </div>
            </div>

            <div
              v-else
              class="halo-ai-message assistant"
              :class="{ error: message.isError }"
            >
              <div class="halo-ai-avatar">
                <SparklesIcon v-if="!message.isError" />
                <AlertCircleIcon v-else />
              </div>
              <div class="halo-ai-assistant-body">
                <details
                  v-if="message.reasoning || message.status"
                  class="halo-ai-thinking"
                  :class="{ live: message.reasoningStreaming }"
                  :open="message.reasoningStreaming || undefined"
                >
                  <summary>
                    <span class="halo-ai-thinking-title">
                      <SparklesIcon />
                      {{ message.reasoningStreaming ? 'AI 思考過程（即時）' : 'AI 思考過程（摘要）' }}
                    </span>
                    <span class="halo-ai-thinking-meta">{{ message.status || '模型提供' }}</span>
                  </summary>
                  <p
                    v-if="message.status && message.status !== '已完成'"
                    class="halo-ai-thinking-status"
                  >
                    {{ message.status }}
                  </p>
                  <pre v-if="message.reasoning">{{ message.reasoning }}</pre>
                  <p v-else class="halo-ai-thinking-empty">
                    模型目前沒有回傳額外思考文字，完成後會顯示執行步驟摘要。
                  </p>
                </details>
                <div class="halo-ai-bubble assistant">
                  <p>{{ message.content }}</p>
                  <time>{{ formatTime(message.createdAt) }}</time>
                </div>

                <div
                  v-if="message.proposal && !message.proposal.dismissed"
                  class="halo-ai-proposal"
                  :class="{ applied: message.proposal.applied }"
                >
                  <div class="halo-ai-proposal-head">
                    <span class="halo-ai-proposal-badge">
                      <WandIcon />
                      {{
                        message.proposal.action === 'replace_selection'
                          ? '段落修改建議'
                          : '全文修改建議'
                      }}
                    </span>
                    <span class="halo-ai-proposal-summary">{{ message.proposal.summary }}</span>
                  </div>

                  <div class="halo-ai-diff">
                    <div class="halo-ai-diff-block before">
                      <div class="halo-ai-diff-label">
                        <span>修改前</span>
                        <small>{{ countCharacters(message.proposal.originalText) }} 字</small>
                      </div>
                      <p>
                        {{
                          previewText(
                            message.proposal.originalText,
                            previewKey(message.id, 'before')
                          )
                        }}
                      </p>
                      <button
                        v-if="canExpand(message.proposal.originalText)"
                        class="halo-ai-expand"
                        type="button"
                        @click="togglePreview(previewKey(message.id, 'before'))"
                      >
                        {{
                          expandedPreviews[previewKey(message.id, 'before')]
                            ? '收合'
                            : '展開全文'
                        }}
                        <ChevronDownIcon
                          :class="{
                            rotated: expandedPreviews[previewKey(message.id, 'before')],
                          }"
                        />
                      </button>
                    </div>

                    <div class="halo-ai-diff-divider" aria-hidden="true">→</div>

                    <div class="halo-ai-diff-block after">
                      <div class="halo-ai-diff-label">
                        <span>修改後</span>
                        <small>{{ countCharacters(message.proposal.proposedText) }} 字</small>
                      </div>
                      <p>
                        {{
                          previewText(
                            message.proposal.proposedText,
                            previewKey(message.id, 'after')
                          )
                        }}
                      </p>
                      <button
                        v-if="canExpand(message.proposal.proposedText)"
                        class="halo-ai-expand"
                        type="button"
                        @click="togglePreview(previewKey(message.id, 'after'))"
                      >
                        {{
                          expandedPreviews[previewKey(message.id, 'after')]
                            ? '收合'
                            : '展開全文'
                        }}
                        <ChevronDownIcon
                          :class="{
                            rotated: expandedPreviews[previewKey(message.id, 'after')],
                          }"
                        />
                      </button>
                    </div>
                  </div>

                  <p v-if="message.proposal.applyError" class="halo-ai-apply-error">
                    <AlertCircleIcon />
                    {{ message.proposal.applyError }}
                  </p>

                  <div class="halo-ai-proposal-actions">
                    <button
                      v-if="!message.proposal.applied"
                      class="halo-ai-button primary small"
                      type="button"
                      @click="applyProposal(message)"
                    >
                      <CheckIcon />
                      套用變更
                    </button>
                    <button
                      v-else
                      class="halo-ai-button success small"
                      type="button"
                      disabled
                    >
                      <CheckIcon />
                      已套用
                    </button>
                    <button
                      v-if="message.proposal.applied && !message.proposal.undone"
                      class="halo-ai-button secondary small"
                      type="button"
                      @click="undoProposal(message)"
                    >
                      <UndoIcon />
                      復原
                    </button>
                    <span v-if="message.proposal.undone" class="halo-ai-undone">已復原</span>
                    <button
                      v-if="!message.proposal.applied"
                      class="halo-ai-button ghost small"
                      type="button"
                      @click="dismissProposal(message)"
                    >
                      捨棄
                    </button>
                  </div>
                </div>
              </div>
            </div>
          </template>

          <div v-if="state.loading" class="halo-ai-message assistant">
            <div class="halo-ai-avatar"><SparklesIcon /></div>
            <div class="halo-ai-assistant-body">
              <div v-if="!isLiveStreaming" class="halo-ai-thinking live">
                <div class="halo-ai-thinking-head">
                  <span class="halo-ai-thinking-title">
                    <SparklesIcon />
                    AI 思考過程（即時）
                  </span>
                  <span class="halo-ai-thinking-meta">進行中</span>
                </div>
                <ol class="halo-ai-thinking-steps">
                  <li class="done">理解你的指示與編輯範圍</li>
                  <li class="active">分析文章上下文並規劃修改</li>
                  <li>檢查輸出格式與安全規則</li>
                </ol>
              </div>
              <div class="halo-ai-bubble assistant loading">
                <span class="halo-ai-typing"><i></i><i></i><i></i></span>
                <span>
                  {{ isLiveStreaming ? `AI 正在即時撰寫文章，${liveWriteLabel}` : 'AI 正在思考並整理修改…' }}{{ elapsedSeconds > 0 ? ` ${elapsedSeconds}s` : '' }}
                </span>
              </div>
            </div>
          </div>
        </div>

        <div v-if="visibleError" class="halo-ai-error-bar" role="alert">
          <AlertCircleIcon />
          <span>{{ visibleError }}</span>
          <button
            type="button"
            aria-label="關閉錯誤訊息"
            @click="clearErrors"
          >
            <CloseIcon />
          </button>
        </div>

        <footer v-if="state.tab === 'edit'" class="halo-ai-composer-wrap">
          <div v-if="state.editingMessageId" class="halo-ai-editing-banner">
            <span>正在編輯已送出的訊息，送出後會重新產生後續回覆。</span>
            <button type="button" @click="cancelEditMessage">取消</button>
          </div>
          <div class="halo-ai-composer" :class="{ 'is-loading': state.loading }">
            <textarea
              ref="composerRef"
              v-model="state.draft"
              class="halo-ai-textarea"
              rows="1"
              :placeholder="
                isSelectionScope
                  ? '告訴 AI 要怎麼修改這段內容…'
                  : state.documentChars === 0
                    ? '文章目前是空的：描述你想寫的文章，我會從零開始即時撰寫…'
                    : '告訴 AI 要怎麼修改這篇文章，或問我任何問題…'
              "
              :disabled="state.loading || !statusConfigured"
              @input="autoResize"
              @keydown="onComposerKeydown"
            ></textarea>
            <button
              v-if="state.loading"
              class="halo-ai-send-button stop"
              type="button"
              aria-label="停止產生"
              title="停止產生"
              @click="stop"
            >
              <StopIcon />
            </button>
            <button
              v-else
              class="halo-ai-send-button"
              type="button"
              :disabled="!canSend"
              :aria-label="state.editingMessageId ? '更新並重新送出' : '傳送'"
              :title="state.editingMessageId ? '更新並重新送出' : '傳送'"
              @click="submit"
            >
              <ArrowUpIcon />
            </button>
          </div>
          <div class="halo-ai-composer-foot">
            <span class="halo-ai-shortcut-hint">
              <kbd>Enter</kbd> 傳送・<kbd>Shift</kbd>+<kbd>Enter</kbd> 換行
            </span>
            <div class="halo-ai-composer-foot-right">
              <span class="halo-ai-scope-note">
                {{ isLiveStreaming || showLiveWriting ? (state.loading ? liveWriteLabel : '即時寫入文章' ) : '以目前全文為上下文' }}
              </span>
              <button
                class="halo-ai-auto-toggle"
                :class="{ active: showLiveWriting ? state.liveWriting : state.autoApply }"
                type="button"
                role="switch"
                :aria-checked="showLiveWriting ? state.liveWriting : state.autoApply"
                :title="showLiveWriting ? 'AI 產生全文時即時寫入編輯器，完成後仍可復原' : 'AI 回覆後直接套用修改，仍可按「復原」還原'"
                @click="showLiveWriting ? setLiveWriting(!state.liveWriting) : controller.setAutoApply(!state.autoApply)"
              >
                <span class="halo-ai-switch"><i></i></span>
                <span>{{ showLiveWriting ? '即時寫入' : '自動套用' }}</span>
              </button>
            </div>
          </div>
        </footer>
      </template>

      <transition name="halo-ai-toast">
        <div v-if="state.toast" class="halo-ai-toast" role="status">
          <CheckIcon />
          {{ state.toast }}
        </div>
      </transition>
    </aside>
  </div>
</template>

<style scoped>
.halo-ai-root {
  --hai-ink: #182038;
  --hai-muted: #667085;
  --hai-soft-muted: #98a2b3;
  --hai-line: rgba(24, 32, 56, 0.1);
  --hai-line-strong: rgba(24, 32, 56, 0.16);
  --hai-surface: #ffffff;
  --hai-surface-soft: #f7f8fc;
  --hai-surface-tint: #f1f3ff;
  --hai-brand: #5552e8;
  --hai-brand-strong: #4338ca;
  --hai-brand-soft: #eef0ff;
  --hai-brand-lighter: #f6f7ff;
  --hai-success: #0d8a5e;
  --hai-success-soft: #e9f9f1;
  --hai-danger: #c4322b;
  --hai-danger-soft: #fff1f0;
  --hai-warning: #b54708;
  --hai-warning-soft: #fff7e8;
  --hai-shadow: 0 28px 80px rgba(22, 27, 65, 0.22), 0 8px 24px rgba(22, 27, 65, 0.1);
  position: relative;
  z-index: 1200;
  color: var(--hai-ink);
  font-family: Inter, "Noto Sans TC", "PingFang TC", "Microsoft JhengHei", system-ui, sans-serif;
  font-size: 14px;
  line-height: 1.55;
  text-align: left;
}

.halo-ai-root *,
.halo-ai-root *::before,
.halo-ai-root *::after {
  box-sizing: border-box;
}

.halo-ai-root button,
.halo-ai-root textarea {
  font: inherit;
}

:global(html.dark) .halo-ai-root,
:global([data-theme="dark"]) .halo-ai-root {
  --hai-ink: #eef1ff;
  --hai-muted: #a9b1c7;
  --hai-soft-muted: #7f89a3;
  --hai-line: rgba(225, 230, 255, 0.11);
  --hai-line-strong: rgba(225, 230, 255, 0.18);
  --hai-surface: #171b2d;
  --hai-surface-soft: #111524;
  --hai-surface-tint: #202443;
  --hai-brand: #8b88ff;
  --hai-brand-strong: #a6a3ff;
  --hai-brand-soft: #292a58;
  --hai-brand-lighter: #1d2040;
  --hai-success: #53d6a1;
  --hai-success-soft: #173b32;
  --hai-danger: #ff8f88;
  --hai-danger-soft: #3b2025;
  --hai-warning: #ffc46b;
  --hai-warning-soft: #3a2d1c;
  --hai-shadow: 0 28px 80px rgba(0, 0, 0, 0.5), 0 8px 24px rgba(0, 0, 0, 0.28);
}

.halo-ai-launcher {
  position: fixed;
  right: 24px;
  bottom: 24px;
  z-index: 1190;
  display: inline-flex;
  align-items: center;
  gap: 9px;
  height: 46px;
  padding: 0 17px 0 10px;
  border: 1px solid rgba(255, 255, 255, 0.24);
  border-radius: 999px;
  background: linear-gradient(135deg, #6d5dfb 0%, #4f46e5 55%, #3730a3 100%);
  color: #ffffff;
  box-shadow: 0 14px 34px rgba(79, 70, 229, 0.38), 0 4px 12px rgba(24, 32, 56, 0.16);
  cursor: pointer;
  transition: transform 180ms ease, box-shadow 180ms ease;
}

.halo-ai-launcher:hover {
  transform: translateY(-2px);
  box-shadow: 0 18px 40px rgba(79, 70, 229, 0.46), 0 5px 14px rgba(24, 32, 56, 0.2);
}

.halo-ai-launcher:active {
  transform: translateY(0);
}

.halo-ai-launcher:focus-visible,
.halo-ai-icon-button:focus-visible,
.halo-ai-segment:focus-visible,
.halo-ai-quick-card:focus-visible,
.halo-ai-send-button:focus-visible,
.halo-ai-button:focus-visible,
.halo-ai-expand:focus-visible {
  outline: 3px solid rgba(109, 93, 251, 0.32);
  outline-offset: 2px;
}

.halo-ai-launcher-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 30px;
  height: 30px;
  border-radius: 50%;
  background: rgba(255, 255, 255, 0.18);
  font-size: 18px;
}

.halo-ai-launcher-label {
  font-size: 14px;
  font-weight: 700;
  letter-spacing: 0.01em;
  white-space: nowrap;
}

.halo-ai-backdrop {
  display: none;
}

.halo-ai-panel {
  position: fixed;
  top: 76px;
  right: 20px;
  bottom: 20px;
  z-index: 1200;
  display: flex;
  flex-direction: column;
  width: min(424px, calc(100vw - 24px));
  overflow: hidden;
  border: 1px solid var(--hai-line);
  border-radius: 22px;
  background: var(--hai-surface);
  box-shadow: var(--hai-shadow);
  animation: halo-ai-panel-in 220ms cubic-bezier(0.22, 1, 0.36, 1);
}

.halo-ai-main-tabs {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 4px;
  padding: 8px 12px;
  border-bottom: 1px solid var(--hai-line);
  background: var(--hai-surface);
}

.halo-ai-main-tab {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  height: 34px;
  padding: 0 10px;
  border: 1px solid transparent;
  border-radius: 10px;
  background: transparent;
  color: var(--hai-muted);
  font-size: 12.5px;
  font-weight: 750;
  cursor: pointer;
  transition: background 140ms ease, border-color 140ms ease, color 140ms ease;
}

.halo-ai-main-tab:hover:not(.active) {
  background: var(--hai-surface-soft);
  color: var(--hai-ink);
}

.halo-ai-main-tab.active {
  border-color: rgba(85, 82, 232, 0.18);
  background: var(--hai-brand-soft);
  color: var(--hai-brand-strong);
}

.halo-ai-main-tab svg {
  font-size: 15px;
}

.halo-ai-cover {
  display: flex;
  flex: 1;
  min-height: 0;
  overflow: hidden;
  background:
    radial-gradient(circle at 100% 0%, rgba(109, 93, 251, 0.08), transparent 28%),
    var(--hai-surface-soft);
}

.halo-ai-cover-scroll {
  width: 100%;
  display: flex;
  flex: 1;
  flex-direction: column;
  gap: 13px;
  min-height: 0;
  padding: 14px;
  overflow-y: auto;
}

.halo-ai-current-cover,
.halo-ai-cover-section,
.halo-ai-cover-result {
  padding: 11px;
  border: 1px solid var(--hai-line);
  border-radius: 14px;
  background: var(--hai-surface);
}

.halo-ai-current-cover img {
  display: block;
  width: 100%;
  aspect-ratio: 16 / 9;
  margin-top: 8px;
  border-radius: 10px;
  object-fit: cover;
}

.halo-ai-cover-section-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 8px;
  color: var(--hai-ink);
  font-size: 12px;
  font-weight: 800;
}

.halo-ai-cover-section-head small {
  max-width: 62%;
  color: var(--hai-soft-muted);
  font-size: 10px;
  font-weight: 500;
  line-height: 1.4;
  text-align: right;
}

.halo-ai-cover-prompt {
  width: 100%;
  min-height: 76px;
  margin-top: 8px;
  padding: 9px 10px;
  border: 1px solid var(--hai-line);
  border-radius: 10px;
  outline: 0;
  resize: vertical;
  background: var(--hai-surface-soft);
  color: var(--hai-ink);
  font-size: 12.5px;
  line-height: 1.55;
}

.halo-ai-cover-prompt:focus {
  border-color: rgba(85, 82, 232, 0.45);
  box-shadow: 0 0 0 3px rgba(85, 82, 232, 0.09);
}

.halo-ai-cover-options {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 6px;
  margin-top: 8px;
}

.halo-ai-cover-options.style-options {
  grid-template-columns: repeat(2, minmax(0, 1fr));
}

.halo-ai-cover-option {
  min-height: 30px;
  padding: 4px 6px;
  border: 1px solid var(--hai-line);
  border-radius: 8px;
  background: var(--hai-surface-soft);
  color: var(--hai-muted);
  font-size: 10.5px;
  font-weight: 700;
  cursor: pointer;
}

.halo-ai-cover-option.active {
  border-color: rgba(85, 82, 232, 0.38);
  background: var(--hai-brand-soft);
  color: var(--hai-brand-strong);
}

.halo-ai-cover-generate,
.halo-ai-cover-apply {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 7px;
  width: 100%;
  min-height: 40px;
  padding: 0 14px;
  border: 0;
  border-radius: 12px;
  background: linear-gradient(135deg, #655cf2, #4d45d9);
  color: #ffffff;
  font-size: 12.5px;
  font-weight: 800;
  box-shadow: 0 7px 18px rgba(79, 70, 229, 0.24);
  cursor: pointer;
}

.halo-ai-cover-generate:disabled,
.halo-ai-cover-apply:disabled {
  opacity: 0.55;
  box-shadow: none;
  cursor: not-allowed;
}

.halo-ai-cover-generate svg.spinning,
.halo-ai-cover-apply svg.spinning {
  animation: halo-ai-spin 1s linear infinite;
}

.halo-ai-cover-loading {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 11px;
  border: 1px dashed rgba(85, 82, 232, 0.28);
  border-radius: 13px;
  background: var(--hai-brand-lighter);
}

.halo-ai-cover-loading > div:nth-child(2) {
  flex: 1;
  min-width: 0;
}

.halo-ai-cover-loading strong {
  color: var(--hai-ink);
  font-size: 11.5px;
}

.halo-ai-cover-loading p {
  margin: 2px 0 0;
  color: var(--hai-muted);
  font-size: 10.5px;
  line-height: 1.4;
}

.halo-ai-cover-loading-visual {
  display: flex;
  align-items: flex-end;
  justify-content: center;
  gap: 3px;
  width: 34px;
  height: 34px;
  padding: 7px;
  border-radius: 10px;
  background: var(--hai-brand-soft);
}

.halo-ai-cover-loading-visual span {
  width: 4px;
  border-radius: 999px;
  background: var(--hai-brand);
  animation: halo-ai-cover-bars 0.9s ease-in-out infinite alternate;
}

.halo-ai-cover-loading-visual span:nth-child(1) {
  height: 10px;
}

.halo-ai-cover-loading-visual span:nth-child(2) {
  height: 18px;
  animation-delay: 120ms;
}

.halo-ai-cover-loading-visual span:nth-child(3) {
  height: 13px;
  animation-delay: 240ms;
}

.halo-ai-cover-preview {
  overflow: hidden;
  margin-top: 8px;
  border-radius: 11px;
  background: var(--hai-surface-soft);
}

.halo-ai-cover-preview img {
  display: block;
  width: 100%;
  height: auto;
}

.halo-ai-cover-prompt-details {
  margin-top: 8px;
  padding: 8px 9px;
  border-radius: 9px;
  background: var(--hai-surface-soft);
}

.halo-ai-cover-prompt-details summary {
  color: var(--hai-muted);
  font-size: 10.5px;
  font-weight: 750;
  cursor: pointer;
}

.halo-ai-cover-prompt-details p {
  margin: 7px 0 5px;
  color: var(--hai-soft-muted);
  font-size: 10px;
  line-height: 1.45;
}

.halo-ai-cover-prompt-details pre {
  max-height: 180px;
  margin: 0;
  padding: 8px;
  overflow: auto;
  border: 1px solid var(--hai-line);
  border-radius: 7px;
  background: var(--hai-surface);
  color: var(--hai-muted);
  font: 10px/1.5 ui-monospace, SFMono-Regular, Consolas, monospace;
  white-space: pre-wrap;
  word-break: break-word;
}
.halo-ai-cover-warnings {
  margin-top: 8px;
  padding: 7px 9px;
  border-radius: 9px;
  background: var(--hai-warning-soft);
}

.halo-ai-cover-warnings p,
.halo-ai-cover-apply-error {
  display: flex;
  align-items: flex-start;
  gap: 5px;
  margin: 0;
  color: var(--hai-warning);
  font-size: 10.5px;
  line-height: 1.45;
}

.halo-ai-cover-apply-error {
  margin-top: 8px;
  color: var(--hai-danger);
}

.halo-ai-cover-warnings svg,
.halo-ai-cover-apply-error svg {
  flex: 0 0 auto;
  margin-top: 1px;
}

.halo-ai-cover-applied {
  display: flex;
  align-items: center;
  gap: 5px;
  margin-top: 9px;
  color: var(--hai-success);
  font-size: 11px;
  font-weight: 750;
}

.halo-ai-cover-apply {
  margin-top: 9px;
}

.halo-ai-cover-footnote {
  margin: 7px 0 0;
  color: var(--hai-soft-muted);
  font-size: 10px;
  line-height: 1.5;
}

.halo-ai-header {
  position: relative;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 16px 16px 14px 18px;
  border-bottom: 1px solid var(--hai-line);
  background:
    radial-gradient(circle at 12% 0%, rgba(124, 92, 255, 0.18), transparent 44%),
    linear-gradient(180deg, var(--hai-brand-lighter), var(--hai-surface));
}

.halo-ai-brand {
  display: flex;
  align-items: center;
  gap: 11px;
  min-width: 0;
}

.halo-ai-brand-mark {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex: 0 0 auto;
  width: 40px;
  height: 40px;
  border-radius: 13px;
  background: linear-gradient(145deg, #7c6cff 0%, #5147dd 60%, #2f2a8d 100%);
  color: #ffffff;
  font-size: 21px;
  box-shadow: 0 8px 18px rgba(79, 70, 229, 0.3), inset 0 1px 0 rgba(255, 255, 255, 0.28);
}

.halo-ai-brand-copy {
  min-width: 0;
}

.halo-ai-title-row {
  display: flex;
  align-items: center;
  gap: 7px;
}

.halo-ai-title-row h2 {
  margin: 0;
  color: var(--hai-ink);
  font-size: 15px;
  font-weight: 800;
  letter-spacing: 0.01em;
  line-height: 1.3;
}

.halo-ai-beta {
  display: inline-flex;
  align-items: center;
  height: 17px;
  padding: 0 6px;
  border: 1px solid rgba(85, 82, 232, 0.2);
  border-radius: 999px;
  background: var(--hai-brand-soft);
  color: var(--hai-brand-strong);
  font-size: 9px;
  font-weight: 800;
  letter-spacing: 0.08em;
}

.halo-ai-status {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
  margin-top: 3px;
  color: var(--hai-muted);
  font-size: 11.5px;
  line-height: 1.3;
}

.halo-ai-status-dot {
  flex: 0 0 auto;
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: var(--hai-soft-muted);
}

.halo-ai-status.ready .halo-ai-status-dot {
  background: #19b77a;
  box-shadow: 0 0 0 3px rgba(25, 183, 122, 0.15);
}

.halo-ai-status.warning .halo-ai-status-dot {
  background: #e68a1f;
}

.halo-ai-status.failed .halo-ai-status-dot {
  background: #df4b42;
}

.halo-ai-status-model {
  overflow: hidden;
  max-width: 170px;
  padding-left: 6px;
  border-left: 1px solid var(--hai-line-strong);
  color: var(--hai-soft-muted);
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 10.5px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.halo-ai-icon-button {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex: 0 0 auto;
  width: 32px;
  height: 32px;
  padding: 0;
  border: 0;
  border-radius: 10px;
  background: transparent;
  color: var(--hai-muted);
  font-size: 19px;
  cursor: pointer;
  transition: background 140ms ease, color 140ms ease;
}

.halo-ai-icon-button:hover {
  background: var(--hai-surface-tint);
  color: var(--hai-ink);
}

.halo-ai-context {
  display: flex;
  flex-direction: column;
  gap: 9px;
  padding: 12px 16px 13px;
  border-bottom: 1px solid var(--hai-line);
  background: var(--hai-surface);
}

.halo-ai-segmented {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 4px;
  padding: 3px;
  border: 1px solid var(--hai-line);
  border-radius: 12px;
  background: var(--hai-surface-soft);
}

.halo-ai-segment {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  height: 31px;
  padding: 0 8px;
  border: 0;
  border-radius: 9px;
  background: transparent;
  color: var(--hai-muted);
  font-size: 12.5px;
  font-weight: 650;
  cursor: pointer;
  transition: background 140ms ease, color 140ms ease, box-shadow 140ms ease;
}

.halo-ai-segment:hover:not(:disabled):not(.active) {
  color: var(--hai-ink);
}

.halo-ai-segment.active {
  background: var(--hai-surface);
  color: var(--hai-brand-strong);
  box-shadow: 0 1px 4px rgba(24, 32, 56, 0.12), 0 0 0 1px rgba(85, 82, 232, 0.08);
}

.halo-ai-segment:disabled {
  cursor: not-allowed;
  opacity: 0.42;
}

.halo-ai-segment svg {
  font-size: 15px;
}

.halo-ai-selection-card {
  padding: 10px 11px 9px;
  border: 1px solid rgba(85, 82, 232, 0.16);
  border-radius: 12px;
  background: var(--hai-brand-lighter);
}

.halo-ai-selection-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.halo-ai-chip {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  color: var(--hai-brand-strong);
  font-size: 11.5px;
  font-weight: 750;
}

.halo-ai-chip svg {
  font-size: 14px;
}

.halo-ai-selection-kind {
  flex: 0 0 auto;
  padding: 1px 7px;
  border-radius: 999px;
  background: var(--hai-surface);
  color: var(--hai-muted);
  font-size: 10.5px;
  font-weight: 600;
}

.halo-ai-selection-preview {
  display: -webkit-box;
  overflow: hidden;
  margin: 6px 0 4px;
  color: var(--hai-ink);
  font-size: 12.5px;
  line-height: 1.55;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 2;
}

.halo-ai-context-hint {
  margin: 0;
  color: var(--hai-soft-muted);
  font-size: 10.5px;
  line-height: 1.4;
}

.halo-ai-document-context {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  min-height: 25px;
}

.halo-ai-context-meta {
  color: var(--hai-muted);
  font-size: 11.5px;
}

.halo-ai-context-warning {
  padding: 2px 7px;
  border-radius: 999px;
  background: var(--hai-warning-soft);
  color: var(--hai-warning);
  font-size: 10.5px;
  font-weight: 650;
}

.halo-ai-state {
  display: flex;
  flex: 1;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 9px;
  padding: 30px 28px 42px;
  overflow-y: auto;
  background: var(--hai-surface-soft);
  text-align: center;
}

.halo-ai-state-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 52px;
  height: 52px;
  margin-bottom: 4px;
  border-radius: 17px;
  background: var(--hai-brand-soft);
  color: var(--hai-brand);
  font-size: 25px;
}

.halo-ai-state-icon.error {
  background: var(--hai-danger-soft);
  color: var(--hai-danger);
}

.halo-ai-state-icon.spinning svg {
  animation: halo-ai-spin 1s linear infinite;
}

.halo-ai-state h3,
.halo-ai-welcome h3 {
  margin: 0;
  color: var(--hai-ink);
  font-size: 16px;
  font-weight: 800;
  line-height: 1.35;
}

.halo-ai-state p {
  max-width: 320px;
  margin: 0;
  color: var(--hai-muted);
  font-size: 12.5px;
  line-height: 1.65;
}

.halo-ai-setup-steps {
  width: 100%;
  max-width: 330px;
  margin: 5px 0 10px;
  padding: 12px 14px 12px 31px;
  border: 1px solid var(--hai-line);
  border-radius: 13px;
  background: var(--hai-surface);
  color: var(--hai-muted);
  font-size: 12px;
  line-height: 1.75;
  text-align: left;
}

.halo-ai-setup-steps strong {
  color: var(--hai-ink);
  font-weight: 750;
}

.halo-ai-fineprint {
  margin-top: 4px !important;
  color: var(--hai-soft-muted) !important;
  font-size: 10.5px !important;
}

.halo-ai-messages {
  display: flex;
  flex: 1;
  flex-direction: column;
  gap: 15px;
  min-height: 0;
  padding: 16px 14px 18px;
  overflow-y: auto;
  background:
    radial-gradient(circle at 100% 0%, rgba(109, 93, 251, 0.08), transparent 28%),
    linear-gradient(180deg, var(--hai-surface-soft), var(--hai-surface-soft));
  scroll-behavior: smooth;
}

.halo-ai-messages::-webkit-scrollbar {
  width: 8px;
}

.halo-ai-messages::-webkit-scrollbar-thumb {
  border: 2px solid transparent;
  border-radius: 999px;
  background: rgba(125, 133, 160, 0.28);
  background-clip: padding-box;
}

.halo-ai-welcome {
  display: flex;
  flex-direction: column;
  align-items: center;
  padding: 8px 4px 4px;
  text-align: center;
}

.halo-ai-welcome-mark {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 50px;
  height: 50px;
  margin-bottom: 11px;
  border: 1px solid rgba(85, 82, 232, 0.18);
  border-radius: 17px;
  background: linear-gradient(145deg, var(--hai-brand-soft), var(--hai-surface));
  color: var(--hai-brand);
  font-size: 25px;
  box-shadow: 0 8px 24px rgba(85, 82, 232, 0.13);
}

.halo-ai-welcome > p {
  max-width: 330px;
  margin: 7px 0 16px;
  color: var(--hai-muted);
  font-size: 12.5px;
  line-height: 1.65;
}

.halo-ai-quick-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 8px;
  width: 100%;
}

.halo-ai-quick-card {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  min-height: 62px;
  padding: 10px 9px;
  border: 1px solid var(--hai-line);
  border-radius: 13px;
  background: var(--hai-surface);
  color: var(--hai-ink);
  text-align: left;
  cursor: pointer;
  transition: border-color 150ms ease, transform 150ms ease, box-shadow 150ms ease;
}

.halo-ai-quick-card:hover {
  border-color: rgba(85, 82, 232, 0.38);
  box-shadow: 0 6px 18px rgba(85, 82, 232, 0.11);
  transform: translateY(-1px);
}

.halo-ai-quick-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex: 0 0 auto;
  width: 27px;
  height: 27px;
  border-radius: 9px;
  background: var(--hai-brand-soft);
  color: var(--hai-brand);
  font-size: 15px;
}

.halo-ai-quick-copy {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.halo-ai-quick-copy strong {
  color: var(--hai-ink);
  font-size: 12.5px;
  font-weight: 750;
  line-height: 1.35;
}

.halo-ai-quick-copy small {
  color: var(--hai-muted);
  font-size: 10.5px;
  line-height: 1.35;
}

.halo-ai-tip {
  width: 100%;
  margin-top: 12px;
  padding: 9px 11px;
  border: 1px dashed var(--hai-line-strong);
  border-radius: 12px;
  background: color-mix(in srgb, var(--hai-surface) 72%, transparent);
  color: var(--hai-muted);
  font-size: 11px;
  line-height: 1.55;
  text-align: left;
}

.halo-ai-tip span {
  display: inline-flex;
  margin-right: 4px;
  padding: 0 6px;
  border-radius: 999px;
  background: var(--hai-brand-soft);
  color: var(--hai-brand-strong);
  font-size: 10px;
  font-weight: 750;
}

.halo-ai-message {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  animation: halo-ai-message-in 200ms ease-out;
}

.halo-ai-message.user {
  justify-content: flex-end;
  padding-left: 34px;
}

.halo-ai-message.assistant {
  padding-right: 4px;
}

.halo-ai-avatar {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex: 0 0 auto;
  width: 27px;
  height: 27px;
  margin-top: 1px;
  border-radius: 9px;
  background: linear-gradient(145deg, #7467ff, #4b42d4);
  color: #ffffff;
  font-size: 14px;
  box-shadow: 0 4px 10px rgba(79, 70, 229, 0.24);
}

.halo-ai-message.error .halo-ai-avatar {
  background: var(--hai-danger-soft);
  color: var(--hai-danger);
  box-shadow: none;
}

.halo-ai-assistant-body {
  display: flex;
  flex: 1;
  flex-direction: column;
  gap: 8px;
  min-width: 0;
}

.halo-ai-thinking {
  overflow: hidden;
  border: 1px solid rgba(85, 82, 232, 0.16);
  border-radius: 12px;
  background: linear-gradient(135deg, var(--hai-brand-lighter), var(--hai-surface));
}

.halo-ai-thinking.live {
  border-color: rgba(85, 82, 232, 0.28);
  box-shadow: 0 4px 14px rgba(79, 70, 229, 0.08);
}

.halo-ai-thinking summary,
.halo-ai-thinking-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 8px 10px;
}

.halo-ai-thinking summary {
  cursor: pointer;
  list-style: none;
}

.halo-ai-thinking summary::-webkit-details-marker {
  display: none;
}

.halo-ai-thinking-title {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  color: var(--hai-brand-strong);
  font-size: 10.5px;
  font-weight: 800;
}

.halo-ai-thinking-meta {
  color: var(--hai-soft-muted);
  font-size: 9.5px;
  font-weight: 600;
}

.halo-ai-thinking[open] summary {
  border-bottom: 1px solid var(--hai-line);
}

.halo-ai-thinking-status,
.halo-ai-thinking-empty {
  margin: 0;
  padding: 7px 10px 0;
  color: var(--hai-muted);
  font-size: 10.5px;
  line-height: 1.5;
}

.halo-ai-thinking pre {
  max-height: 220px;
  margin: 7px 10px 10px;
  padding: 8px;
  overflow: auto;
  border-radius: 8px;
  background: var(--hai-surface-soft);
  color: var(--hai-muted);
  font: 10.5px/1.55 ui-monospace, SFMono-Regular, Consolas, monospace;
  white-space: pre-wrap;
  word-break: break-word;
}

.halo-ai-thinking-steps {
  margin: 7px 10px 10px;
  padding-left: 19px;
  color: var(--hai-muted);
  font-size: 10.5px;
  line-height: 1.65;
}

.halo-ai-thinking-steps li.done {
  color: var(--hai-success);
}

.halo-ai-thinking-steps li.active {
  color: var(--hai-brand-strong);
  font-weight: 750;
}
.halo-ai-bubble {
  position: relative;
  max-width: 100%;
  padding: 9px 11px 7px;
  border-radius: 14px;
  font-size: 12.8px;
  line-height: 1.62;
}

.halo-ai-bubble p {
  margin: 0;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}

.halo-ai-bubble time {
  display: block;
  margin-top: 4px;
  color: var(--hai-soft-muted);
  font-size: 9.5px;
  line-height: 1.2;
  text-align: right;
}

.halo-ai-bubble.user {
  border-bottom-right-radius: 5px;
  background: linear-gradient(135deg, #5d55eb, #4c44d4);
  color: #ffffff;
  box-shadow: 0 6px 16px rgba(79, 70, 229, 0.2);
}

.halo-ai-user-actions {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 8px;
  margin-top: 4px;
}

.halo-ai-user-actions time {
  margin-top: 0;
}

.halo-ai-edit-message {
  padding: 0;
  border: 0;
  background: transparent;
  color: rgba(255, 255, 255, 0.78);
  font-size: 9.5px;
  line-height: 1.2;
  cursor: pointer;
  text-decoration: underline;
  text-underline-offset: 2px;
}

.halo-ai-edit-message:hover {
  color: #ffffff;
}
.halo-ai-bubble.user time {
  color: rgba(255, 255, 255, 0.68);
}

.halo-ai-bubble.assistant {
  border: 1px solid var(--hai-line);
  border-top-left-radius: 5px;
  background: var(--hai-surface);
  color: var(--hai-ink);
  box-shadow: 0 2px 8px rgba(24, 32, 56, 0.04);
}

.halo-ai-message.error .halo-ai-bubble.assistant {
  border-color: rgba(196, 50, 43, 0.2);
  background: var(--hai-danger-soft);
  color: var(--hai-danger);
}

.halo-ai-bubble.loading {
  display: inline-flex;
  align-items: center;
  gap: 9px;
  color: var(--hai-muted);
}

.halo-ai-typing {
  display: inline-flex;
  align-items: center;
  gap: 3px;
}

.halo-ai-typing i {
  display: block;
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: var(--hai-brand);
  animation: halo-ai-bounce 1.15s infinite ease-in-out;
}

.halo-ai-typing i:nth-child(2) {
  animation-delay: 0.14s;
}

.halo-ai-typing i:nth-child(3) {
  animation-delay: 0.28s;
}

.halo-ai-proposal {
  overflow: hidden;
  border: 1px solid rgba(85, 82, 232, 0.2);
  border-radius: 15px;
  background: var(--hai-surface);
  box-shadow: 0 8px 24px rgba(44, 48, 104, 0.08);
}

.halo-ai-proposal.applied {
  border-color: rgba(13, 138, 94, 0.24);
}

.halo-ai-proposal-head {
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding: 10px 11px 9px;
  border-bottom: 1px solid var(--hai-line);
  background: linear-gradient(180deg, var(--hai-brand-lighter), var(--hai-surface));
}

.halo-ai-proposal-badge {
  display: inline-flex;
  align-items: center;
  align-self: flex-start;
  gap: 5px;
  padding: 2px 7px 2px 6px;
  border-radius: 999px;
  background: var(--hai-brand-soft);
  color: var(--hai-brand-strong);
  font-size: 10.5px;
  font-weight: 800;
}

.halo-ai-proposal-badge svg {
  font-size: 12px;
}

.halo-ai-proposal-summary {
  color: var(--hai-muted);
  font-size: 11.5px;
  line-height: 1.45;
}

.halo-ai-diff {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: 10px;
}

.halo-ai-diff-block {
  padding: 8px 9px;
  border: 1px solid var(--hai-line);
  border-radius: 10px;
  background: var(--hai-surface-soft);
}

.halo-ai-diff-block.before {
  border-left: 3px solid #d97773;
}

.halo-ai-diff-block.after {
  border-left: 3px solid #24a978;
  background: color-mix(in srgb, var(--hai-success-soft) 48%, var(--hai-surface));
}

.halo-ai-diff-label {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 4px;
}

.halo-ai-diff-label span {
  color: var(--hai-muted);
  font-size: 10.5px;
  font-weight: 750;
  letter-spacing: 0.03em;
}

.halo-ai-diff-label small {
  color: var(--hai-soft-muted);
  font-size: 10px;
}

.halo-ai-diff-block p {
  margin: 0;
  color: var(--hai-ink);
  font-size: 12px;
  line-height: 1.62;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}

.halo-ai-diff-divider {
  align-self: center;
  color: var(--hai-soft-muted);
  font-size: 14px;
  line-height: 1;
  transform: rotate(90deg);
}

.halo-ai-expand {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  margin-top: 5px;
  padding: 0;
  border: 0;
  background: transparent;
  color: var(--hai-brand-strong);
  font-size: 10.5px;
  font-weight: 700;
  cursor: pointer;
}

.halo-ai-expand svg {
  font-size: 13px;
  transition: transform 160ms ease;
}

.halo-ai-expand svg.rotated {
  transform: rotate(180deg);
}

.halo-ai-apply-error {
  display: flex;
  align-items: flex-start;
  gap: 5px;
  margin: 0;
  padding: 0 11px 8px;
  color: var(--hai-danger);
  font-size: 11px;
  line-height: 1.5;
}

.halo-ai-apply-error svg {
  flex: 0 0 auto;
  margin-top: 2px;
  font-size: 13px;
}

.halo-ai-proposal-actions {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 7px;
  padding: 9px 10px 10px;
  border-top: 1px solid var(--hai-line);
  background: var(--hai-surface);
}

.halo-ai-button {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 5px;
  min-height: 34px;
  padding: 0 13px;
  border: 1px solid transparent;
  border-radius: 10px;
  font-size: 12px;
  font-weight: 750;
  cursor: pointer;
  transition: transform 140ms ease, box-shadow 140ms ease, background 140ms ease, opacity 140ms ease;
}

.halo-ai-button.small {
  min-height: 31px;
  padding: 0 11px;
  border-radius: 9px;
  font-size: 11.5px;
}

.halo-ai-button svg {
  font-size: 14px;
}

.halo-ai-button.primary {
  background: linear-gradient(135deg, #655cf2, #4d45d9);
  color: #ffffff;
  box-shadow: 0 5px 14px rgba(79, 70, 229, 0.25);
}

.halo-ai-button.primary:hover {
  transform: translateY(-1px);
  box-shadow: 0 8px 18px rgba(79, 70, 229, 0.32);
}

.halo-ai-button.secondary {
  border-color: var(--hai-line-strong);
  background: var(--hai-surface);
  color: var(--hai-ink);
}

.halo-ai-button.secondary:hover,
.halo-ai-button.ghost:hover {
  background: var(--hai-surface-tint);
}

.halo-ai-button.ghost {
  background: transparent;
  color: var(--hai-muted);
}

.halo-ai-button.success {
  background: var(--hai-success-soft);
  color: var(--hai-success);
  cursor: default;
}

.halo-ai-undone {
  color: var(--hai-soft-muted);
  font-size: 11px;
  font-weight: 650;
}

.halo-ai-error-bar {
  display: flex;
  align-items: flex-start;
  gap: 7px;
  padding: 8px 12px;
  border-top: 1px solid rgba(196, 50, 43, 0.16);
  background: var(--hai-danger-soft);
  color: var(--hai-danger);
  font-size: 11.5px;
  line-height: 1.5;
}

.halo-ai-error-bar > svg {
  flex: 0 0 auto;
  margin-top: 2px;
  font-size: 14px;
}

.halo-ai-error-bar > span {
  flex: 1;
}

.halo-ai-error-bar button {
  display: inline-flex;
  flex: 0 0 auto;
  padding: 1px;
  border: 0;
  border-radius: 5px;
  background: transparent;
  color: inherit;
  font-size: 14px;
  cursor: pointer;
}

.halo-ai-editing-banner {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 8px;
  padding: 7px 9px;
  border: 1px solid rgba(85, 82, 232, 0.2);
  border-radius: 10px;
  background: var(--hai-brand-lighter);
  color: var(--hai-brand-strong);
  font-size: 10.5px;
  line-height: 1.4;
}

.halo-ai-editing-banner button {
  flex: 0 0 auto;
  padding: 0;
  border: 0;
  background: transparent;
  color: var(--hai-muted);
  font-size: 10px;
  cursor: pointer;
  text-decoration: underline;
}
.halo-ai-composer-wrap {
  padding: 10px 12px 11px;
  border-top: 1px solid var(--hai-line);
  background: var(--hai-surface);
}

.halo-ai-composer {
  display: flex;
  align-items: flex-end;
  gap: 8px;
  padding: 7px 7px 7px 11px;
  border: 1px solid var(--hai-line-strong);
  border-radius: 15px;
  background: var(--hai-surface);
  box-shadow: 0 2px 8px rgba(24, 32, 56, 0.04);
  transition: border-color 150ms ease, box-shadow 150ms ease;
}

.halo-ai-composer:focus-within {
  border-color: rgba(85, 82, 232, 0.56);
  box-shadow: 0 0 0 3px rgba(85, 82, 232, 0.11);
}

.halo-ai-composer.is-loading {
  background: var(--hai-surface-soft);
}

.halo-ai-textarea {
  flex: 1;
  min-height: 24px;
  max-height: 136px;
  padding: 4px 0;
  border: 0;
  outline: 0;
  resize: none;
  background: transparent;
  color: var(--hai-ink);
  font-size: 12.8px;
  line-height: 1.55;
  scrollbar-width: thin;
}

.halo-ai-textarea::placeholder {
  color: var(--hai-soft-muted);
}

.halo-ai-textarea:disabled {
  cursor: not-allowed;
}

.halo-ai-send-button {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex: 0 0 auto;
  width: 32px;
  height: 32px;
  padding: 0;
  border: 0;
  border-radius: 11px;
  background: linear-gradient(135deg, #665df4, #4b43d4);
  color: #ffffff;
  font-size: 17px;
  box-shadow: 0 5px 12px rgba(79, 70, 229, 0.26);
  cursor: pointer;
  transition: transform 140ms ease, opacity 140ms ease, box-shadow 140ms ease;
}

.halo-ai-send-button:hover:not(:disabled) {
  transform: translateY(-1px);
  box-shadow: 0 7px 15px rgba(79, 70, 229, 0.34);
}

.halo-ai-send-button:disabled {
  background: var(--hai-surface-tint);
  color: var(--hai-soft-muted);
  box-shadow: none;
  cursor: not-allowed;
}

.halo-ai-send-button.stop {
  background: var(--hai-danger-soft);
  color: var(--hai-danger);
  box-shadow: none;
}

.halo-ai-composer-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-top: 7px;
  color: var(--hai-soft-muted);
  font-size: 10px;
  line-height: 1.4;
}

.halo-ai-composer-foot kbd {
  display: inline-block;
  padding: 0 4px;
  border: 1px solid var(--hai-line);
  border-radius: 4px;
  background: var(--hai-surface-soft);
  color: var(--hai-muted);
  font-family: inherit;
  font-size: 9.5px;
}

.halo-ai-composer-foot-right {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  flex-wrap: wrap;
  gap: 7px;
}

.halo-ai-scope-note {
  flex: 0 0 auto;
  color: var(--hai-muted);
  font-weight: 650;
}

.halo-ai-auto-toggle {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 0;
  border: 0;
  background: transparent;
  color: var(--hai-soft-muted);
  font-size: 10px;
  font-weight: 650;
  cursor: pointer;
}

.halo-ai-auto-toggle.active {
  color: var(--hai-brand-strong);
}

.halo-ai-switch {
  position: relative;
  display: inline-flex;
  align-items: center;
  width: 24px;
  height: 14px;
  padding: 2px;
  border-radius: 999px;
  background: var(--hai-line-strong);
  transition: background 160ms ease;
}

.halo-ai-switch i {
  display: block;
  width: 10px;
  height: 10px;
  border-radius: 50%;
  background: var(--hai-surface);
  box-shadow: 0 1px 3px rgba(24, 32, 56, 0.2);
  transition: transform 160ms ease;
}

.halo-ai-auto-toggle.active .halo-ai-switch {
  background: var(--hai-brand);
}

.halo-ai-auto-toggle.active .halo-ai-switch i {
  transform: translateX(10px);
}

.halo-ai-toast {
  position: absolute;
  right: 14px;
  bottom: 92px;
  left: 14px;
  z-index: 5;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  padding: 9px 12px;
  border: 1px solid rgba(13, 138, 94, 0.24);
  border-radius: 12px;
  background: var(--hai-surface);
  color: var(--hai-success);
  font-size: 12px;
  font-weight: 700;
  box-shadow: 0 10px 28px rgba(24, 32, 56, 0.16);
  pointer-events: none;
}

.halo-ai-toast svg {
  font-size: 15px;
}

.halo-ai-toast-enter-active,
.halo-ai-toast-leave-active {
  transition: opacity 180ms ease, transform 180ms ease;
}

.halo-ai-toast-enter-from,
.halo-ai-toast-leave-to {
  opacity: 0;
  transform: translateY(8px);
}

@keyframes halo-ai-panel-in {
  from {
    opacity: 0;
    transform: translateY(10px) scale(0.985);
  }
  to {
    opacity: 1;
    transform: translateY(0) scale(1);
  }
}

@keyframes halo-ai-message-in {
  from {
    opacity: 0;
    transform: translateY(5px);
  }
  to {
    opacity: 1;
    transform: translateY(0);
  }
}

@keyframes halo-ai-spin {
  to {
    transform: rotate(360deg);
  }
}

@keyframes halo-ai-cover-bars {
  from {
    transform: scaleY(0.55);
    opacity: 0.55;
  }
  to {
    transform: scaleY(1);
    opacity: 1;
  }
}

@keyframes halo-ai-bounce {
  0%,
  80%,
  100% {
    opacity: 0.4;
    transform: translateY(0);
  }
  40% {
    opacity: 1;
    transform: translateY(-4px);
  }
}

@media (max-width: 720px) {
  .halo-ai-backdrop {
    position: fixed;
    inset: 0;
    z-index: 1195;
    display: block;
    background: rgba(15, 20, 42, 0.36);
    backdrop-filter: blur(2px);
  }

  .halo-ai-panel {
    top: 12px;
    right: 12px;
    bottom: 12px;
    left: 12px;
    width: auto;
    border-radius: 19px;
  }

  .halo-ai-launcher {
    right: 16px;
    bottom: 16px;
  }

  .halo-ai-quick-grid {
    grid-template-columns: 1fr;
  }
}

@media (max-width: 420px) {
  .halo-ai-launcher {
    padding-right: 10px;
  }

  .halo-ai-launcher-label {
    display: none;
  }

  .halo-ai-shortcut-hint {
    display: none;
  }

  .halo-ai-composer-foot {
    justify-content: flex-end;
  }
}

@media (prefers-reduced-motion: reduce) {
  .halo-ai-panel,
  .halo-ai-message,
  .halo-ai-typing i,
  .halo-ai-state-icon.spinning svg {
    animation: none;
  }

  .halo-ai-messages {
    scroll-behavior: auto;
  }
}
</style>





















