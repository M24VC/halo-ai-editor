import { consoleApiClient, type Attachment } from '@halo-dev/api-client'
import { axiosInstance } from '@halo-dev/api-client'
import type { CoverGenerateRequest, CoverGenerationResponse } from '@/editor/types'

const BASE_PATH = '/apis/console.api.halo-ai-editor.halo.run/v1alpha1'

export async function requestCoverGeneration(
  payload: CoverGenerateRequest,
  signal?: AbortSignal
): Promise<CoverGenerationResponse> {
  const { data } = await axiosInstance.post<CoverGenerationResponse>(
    `${BASE_PATH}/cover/-/generate`,
    payload,
    { signal }
  )
  return data
}

export function coverPreviewUrl(result: CoverGenerationResponse): string {
  if (result.base64) {
    const mediaType = result.mediaType || 'image/png'
    return `data:${mediaType};base64,${result.base64}`
  }
  return result.url || ''
}

export async function uploadGeneratedCover(
  result: CoverGenerationResponse
): Promise<Attachment> {
  let request: { file?: File; filename?: string; url?: string }

  if (result.base64) {
    const mediaType = result.mediaType || 'image/png'
    const bytes = decodeBase64(result.base64)
    const blob = new Blob([bytes], { type: mediaType })
    const filename = sanitizeFilename(result.filename, mediaType)
    request = { file: new File([blob], filename, { type: mediaType }) }
  } else if (result.url) {
    request = {
      url: result.url,
      filename: sanitizeFilename(result.filename, result.mediaType),
    }
  } else {
    throw new Error('AI 模型沒有回傳可用的圖片資料，請重新生成。')
  }

  const { data } = await consoleApiClient.storage.attachment.uploadAttachmentForConsole(request)
  return data
}

function decodeBase64(value: string): ArrayBuffer {
  let normalized = value.trim()
  const comma = normalized.indexOf(',')
  if (normalized.toLowerCase().startsWith('data:') && comma > 0) {
    normalized = normalized.slice(comma + 1)
  }
  normalized = normalized.replace(/\s+/g, '')
  if (!normalized) {
    throw new Error('AI 模型回傳了空白的圖片資料，請重新生成。')
  }
  let binary: string
  try {
    binary = window.atob(normalized)
  } catch {
    throw new Error('AI 模型回傳的圖片資料格式錯誤，請重新生成。')
  }
  const bytes = new Uint8Array(binary.length)
  for (let index = 0; index < binary.length; index += 1) {
    bytes[index] = binary.charCodeAt(index)
  }
  return bytes.buffer as ArrayBuffer
}

function sanitizeFilename(filename: string | undefined, mediaType: string | undefined): string {
  const fallbackExtension = extensionFor(mediaType)
  const raw = (filename || '').trim().split(/[\\/]/).pop() || ''
  const cleaned = raw.replace(/[^a-zA-Z0-9._-]/g, '-').replace(/^-+|-+$/g, '')
  if (cleaned && /\.[a-zA-Z0-9]{2,5}$/.test(cleaned)) {
    const dot = cleaned.lastIndexOf('.')
    return `${cleaned.slice(0, dot).slice(0, 90)}.${fallbackExtension}`
  }
  const base = cleaned || `halo-ai-cover-${Date.now()}`
  return `${base.slice(0, 80)}.${fallbackExtension}`
}

function extensionFor(mediaType: string | undefined): string {
  switch ((mediaType || '').toLowerCase()) {
    case 'image/jpeg':
    case 'image/jpg':
      return 'jpg'
    case 'image/webp':
      return 'webp'
    case 'image/gif':
      return 'gif'
    default:
      return 'png'
  }
}






