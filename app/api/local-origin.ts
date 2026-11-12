const LOOPBACK_HOSTS = new Set(['localhost', '127.0.0.1', '::1'])

/** Accepts localhost/127.0.0.1 aliases for the same local app origin. */
export function isEquivalentLoopbackOrigin(requestUrl: string, origin: string | null): boolean {
  if (!origin) return false
  try {
    const target = new URL(requestUrl)
    const source = new URL(origin)
    if (target.protocol !== source.protocol) return false
    const targetPort = target.port || (target.protocol === 'https:' ? '443' : '80')
    const sourcePort = source.port || (source.protocol === 'https:' ? '443' : '80')
    return targetPort === sourcePort &&
      LOOPBACK_HOSTS.has(target.hostname.toLowerCase()) &&
      LOOPBACK_HOSTS.has(source.hostname.toLowerCase())
  } catch {
    return false
  }
}
