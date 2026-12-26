import { afterEach, describe, expect, it, vi } from 'vitest'
import { coverPreviewUrl, requestCoverGeneration, uploadGeneratedCover } from '../cover'
import type { CoverGenerateRequest, CoverGenerationResponse } from '@/editor/types'

const { post, uploadAttachmentForConsole } = vi.hoisted(() => ({
  post: vi.fn(),
  uploadAttachmentForConsole: vi.fn(),
}))

vi.mock('@halo-dev/api-client', () => ({
  axiosInstance: {
    post,
  },
  consoleApiClient: {
    storage: {
      attachment: {
        uploadAttachmentForConsole,
      },
    },
  },
}))

function response(overrides: Partial<CoverGenerationResponse>): CoverGenerationResponse {
  return {
    model: 'cover-model',
    mediaType: 'image/png',
    filename: 'cover.png',
    base64: '',
    url: '',
    prompt: 'prompt',
    style: 'auto',
    aspectRatio: '16:9',
    warnings: [],
    ...overrides,
  }
}

afterEach(() => {
  post.mockReset()
  uploadAttachmentForConsole.mockReset()
})

describe('cover API helpers', () => {
  it('sends the selected style and aspect ratio to the cover endpoint', async () => {
    const payload: CoverGenerateRequest = {
      instruction: '安靜的晨間咖啡館',
      title: '慢慢喝一杯咖啡',
      excerpt: '文章摘要',
      locale: 'zh-TW',
      style: 'photography',
      aspectRatio: '4:3',
    }
    post.mockResolvedValue({ data: response({ style: 'photography', aspectRatio: '4:3' }) })

    const result = await requestCoverGeneration(payload)

    expect(post).toHaveBeenCalledWith(
      '/apis/console.api.halo-ai-editor.halo.run/v1alpha1/cover/-/generate',
      payload,
      { signal: undefined }
    )
    expect(result.style).toBe('photography')
  })

  it('builds a data URL for base64 images', () => {
    expect(coverPreviewUrl(response({ base64: 'AQID' }))).toBe('data:image/png;base64,AQID')
  })

  it('uses the provider URL when no base64 image is present', () => {
    expect(coverPreviewUrl(response({ url: 'https://cdn.example.com/cover.webp' }))).toBe(
      'https://cdn.example.com/cover.webp'
    )
  })

  it('uploads a base64 image as a media-library file', async () => {
    uploadAttachmentForConsole.mockResolvedValue({
      data: { metadata: { name: 'cover' }, status: { permalink: '/upload/cover.png' } },
    })

    const attachment = await uploadGeneratedCover(response({ base64: 'AQID' }))

    expect(attachment.status?.permalink).toBe('/upload/cover.png')
    const request = uploadAttachmentForConsole.mock.calls[0][0]
    expect(request.file).toBeInstanceOf(File)
    expect(request.file.name).toBe('cover.png')
    expect(request.file.type).toBe('image/png')
  })

  it('asks Halo to transfer URL-backed generated images into the media library', async () => {
    uploadAttachmentForConsole.mockResolvedValue({
      data: { metadata: { name: 'cover' }, status: { permalink: '/upload/cover.png' } },
    })

    await uploadGeneratedCover(
      response({ url: 'https://cdn.example.com/generated', mediaType: 'image/jpeg' })
    )

    expect(uploadAttachmentForConsole).toHaveBeenCalledWith({
      url: 'https://cdn.example.com/generated',
      filename: 'cover.jpg',
    })
  })

  it('rejects an empty generated image', async () => {
    await expect(uploadGeneratedCover(response({}))).rejects.toThrow('沒有回傳可用的圖片資料')
    expect(uploadAttachmentForConsole).not.toHaveBeenCalled()
  })
})