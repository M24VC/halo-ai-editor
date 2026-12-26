export function htmlToPlainText(html: string): string {
  if (!html) {
    return ''
  }
  const doc = new DOMParser().parseFromString(html, 'text/html')
  doc.querySelectorAll('script, style, noscript, template').forEach((element) => element.remove())
  doc.querySelectorAll('br').forEach((element) => element.replaceWith('\n'))
  doc
    .querySelectorAll('p, div, li, h1, h2, h3, h4, h5, h6, blockquote, pre, tr')
    .forEach((element) => element.append('\n'))

  const text = doc.body.textContent ?? ''
  return text
    .replace(/\r/g, '')
    .replace(/[ \t]+\n/g, '\n')
    .replace(/\n[ \t]+/g, '\n')
    .replace(/\n{3,}/g, '\n\n')
    .trim()
}

export function normalizeReplacementHtml(html: string, inline: boolean): string {
  let result = html.trim()
  if (!inline) {
    return result
  }
  const match = result.match(/^<p(?:\s[^>]*)?>([\s\S]*)<\/p>$/i)
  if (match && !/<p[\s>]/i.test(match[1])) {
    result = match[1].trim()
  }
  return result
}

export function countCharacters(text: string): number {
  return Array.from(text).length
}

export function shorten(text: string, max = 120): string {
  const normalized = text.replace(/\s+/g, ' ').trim()
  const characters = Array.from(normalized)
  if (characters.length <= max) {
    return normalized
  }
  return `${characters.slice(0, max).join('')}…`
}
