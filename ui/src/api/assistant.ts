import { axiosInstance } from '@halo-dev/api-client'
import axios from 'axios'
import type {
  AssistantChatRequest,
  AssistantChatResponse,
  AssistantStatus,
} from '@/editor/types'

const BASE_PATH = '/apis/console.api.halo-ai-editor.halo.run/v1alpha1'

export async function fetchAssistantStatus(): Promise<AssistantStatus> {
  const { data } = await axiosInstance.get<AssistantStatus>(`${BASE_PATH}/assistant/-/status`)
  return data
}

export async function requestAssistantEdit(
  payload: AssistantChatRequest,
  signal?: AbortSignal
): Promise<AssistantChatResponse> {
  const { data } = await axiosInstance.post<AssistantChatResponse>(`${BASE_PATH}/assistant/-/chat`, payload, {
    signal,
  })
  return data
}

export function getApiErrorMessage(error: unknown): string {
  if (axios.isCancel(error)) {
    return '已停止產生。'
  }
  if (axios.isAxiosError(error)) {
    const response = error.response
    const data = response?.data as { error?: string; message?: string } | undefined
    if (data?.error) {
      return data.error
    }
    if (data?.message) {
      return data.message
    }
    if (!response) {
      if (error.code === 'ECONNABORTED') {
        return 'AI 服務回應逾時，請稍後再試。'
      }
      return '無法連線到 Halo 伺服器，請檢查網路後再試。'
    }
    switch (response.status) {
      case 401:
        return '登入狀態已失效，請重新整理頁面後再試。'
      case 403:
        return '目前帳號沒有使用 AI 功能的權限，請聯絡管理員開通文章管理與媒體庫權限。'
      case 404:
        return '找不到 AI 功能 API，請確認外掛已啟用且 Halo 版本為 2.28 以上。'
      case 429:
        return 'AI 服務暫時達到速率或額度上限，請稍後再試。'
      case 502:
      case 503:
      case 504:
        return 'AI 服務暫時無法使用，請稍後再試。'
      default:
        return `請求失敗（HTTP ${response.status}），請稍後再試。`
    }
  }
  if (error instanceof Error && error.message) {
    return error.message
  }
  return '發生未預期的錯誤，請稍後再試。'
}

