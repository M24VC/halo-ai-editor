import { describe, expect, it } from 'vitest'
import { countCharacters, htmlToPlainText, normalizeReplacementHtml, shorten } from '../html'

describe('html utilities', () => {
  it('converts rich HTML to readable plain text without active content', () => {
    const html = '<h2>標題</h2><p>第一段<br>換行</p><script>alert(1)</script><p>第二段</p>'
    expect(htmlToPlainText(html)).toBe('標題\n第一段\n換行\n第二段')
  })

  it('unwraps a single paragraph only for inline selections', () => {
    expect(normalizeReplacementHtml('<p><strong>更流暢</strong>的文字</p>', true)).toBe(
      '<strong>更流暢</strong>的文字'
    )
    expect(normalizeReplacementHtml('<p>第一段</p><p>第二段</p>', true)).toBe('<p>第一段</p><p>第二段</p>')
    expect(normalizeReplacementHtml('<p>完整段落</p>', false)).toBe('<p>完整段落</p>')
  })

  it('counts Unicode code points and shortens long previews', () => {
    expect(countCharacters('你好😀')).toBe(3)
    expect(shorten('這是一段很長的文字', 4)).toBe('這是一段…')
  })
})

