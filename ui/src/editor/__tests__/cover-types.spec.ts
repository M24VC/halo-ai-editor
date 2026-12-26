import { describe, expect, it } from 'vitest'
import { normalizeCoverAspectRatio, normalizeCoverStyle } from '../types'

describe('cover option normalization', () => {
  it('accepts supported cover styles', () => {
    expect(normalizeCoverStyle('editorial')).toBe('editorial')
    expect(normalizeCoverStyle('photography')).toBe('photography')
  })

  it('falls back to safe defaults for unsupported values', () => {
    expect(normalizeCoverStyle('unknown')).toBe('auto')
    expect(normalizeCoverStyle('')).toBe('auto')
    expect(normalizeCoverAspectRatio('4:3')).toBe('4:3')
    expect(normalizeCoverAspectRatio('unknown')).toBe('16:9')
  })
})
