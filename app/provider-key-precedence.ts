export type ProviderKeySource = 'server' | 'session' | 'legacy' | 'none'

export type ProviderKeyResolution = {
  key: string
  source: ProviderKeySource
  clearBrowserCopies: boolean
}

/** Resolve provider credentials without allowing a stale browser copy to replace a PC key. */
export function resolveProviderKey(
  serverConfigured: boolean,
  sessionValue: string | null | undefined,
  legacyValue: string | null | undefined,
): ProviderKeyResolution {
  if (serverConfigured) {
    return { key: '', source: 'server', clearBrowserCopies: true }
  }

  const sessionKey = sessionValue || ''
  if (sessionKey) {
    return { key: sessionKey, source: 'session', clearBrowserCopies: false }
  }

  const legacyKey = legacyValue || ''
  if (legacyKey) {
    return { key: legacyKey, source: 'legacy', clearBrowserCopies: false }
  }

  return { key: '', source: 'none', clearBrowserCopies: false }
}
