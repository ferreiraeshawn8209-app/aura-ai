/** Accept only ordinary web URLs before handing them to Windows' default browser. */
export function parseSafeWebsiteUrl(value: unknown): URL | null {
  if (typeof value !== 'string' || value.length === 0 || value.length > 2048 || /[\u0000-\u001f\u007f]/.test(value)) {
    return null
  }

  const candidate = value.trim()
  if (!/^https?:\/\//i.test(candidate)) return null

  try {
    const url = new URL(candidate)
    if (url.protocol !== 'http:' && url.protocol !== 'https:') return null
    if (!url.hostname || url.username || url.password) return null
    if (url.hostname === '0.0.0.0' || url.hostname === '::' || url.hostname === '[::]') return null
    return url
  } catch {
    return null
  }
}
