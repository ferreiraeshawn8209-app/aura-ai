import { elevenLabsKey, isSameOriginRequest, keyMissingResponse } from '../shared'

export const runtime = 'nodejs'

type ElevenVoice = {
  voice_id?: unknown
  name?: unknown
  category?: unknown
  labels?: unknown
}

function voiceGender(name: string, label?: string): 'male' | 'female' | 'other' {
  const explicit = label?.trim().toLowerCase()
  if (explicit === 'male' || explicit === 'masculine' || explicit === 'man') return 'male'
  if (explicit === 'female' || explicit === 'feminine' || explicit === 'woman') return 'female'
  if (/(?:^|[\s_-])(?:female|feminine|woman|women)(?:$|[\s_-])/i.test(name)) return 'female'
  if (/(?:^|[\s_-])(?:male|masculine|man|men)(?:$|[\s_-])/i.test(name)) return 'male'
  return 'other'
}

function voiceAccent(name: string, label?: string): string {
  const explicit = label?.trim()
  if (explicit) return explicit
  return /\baustrian\b/i.test(name) ? 'Austrian German' : ''
}

export async function GET(request: Request) {
  if (!isSameOriginRequest(request)) {
    return Response.json({ error: 'Voice settings can only be loaded from Aura.' }, { status: 403 })
  }
  const key = elevenLabsKey()
  if (!key) return keyMissingResponse()

  try {
    const allVoices: unknown[] = []
    const seenTokens = new Set<string>()
    let nextPageToken: string | undefined
    let hasMore = true
    for (let page = 0; page < 10 && hasMore; page += 1) {
      const url = new URL('https://api.elevenlabs.io/v2/voices')
      url.searchParams.set('voice_type', 'saved')
      url.searchParams.set('page_size', '100')
      if (nextPageToken) url.searchParams.set('next_page_token', nextPageToken)
      const response = await fetch(url, {
        headers: { 'xi-api-key': key },
        cache: 'no-store',
        signal: AbortSignal.any([request.signal, AbortSignal.timeout(10_000)]),
      })
      if (!response.ok) {
        const error = response.status === 401 || response.status === 403
          ? 'ElevenLabs did not accept the key or it needs Voices read access.'
          : response.status === 429
            ? 'ElevenLabs is busy or the account has reached its request limit. Try again shortly.'
            : `ElevenLabs could not load voices (${response.status}).`
        return Response.json({ error }, { status: response.status })
      }
      const payload = await response.json() as { voices?: unknown; has_more?: unknown; next_page_token?: unknown }
      if (Array.isArray(payload.voices)) allVoices.push(...payload.voices)
      hasMore = payload.has_more === true
      const token = typeof payload.next_page_token === 'string' ? payload.next_page_token.trim() : ''
      if (!hasMore || !token || seenTokens.has(token)) break
      seenTokens.add(token)
      nextPageToken = token
    }
    const voices = allVoices.flatMap((value) => {
      if (!value || typeof value !== 'object') return []
      const voice = value as ElevenVoice
      if (typeof voice.voice_id !== 'string' || typeof voice.name !== 'string') return []
      const labels = voice.labels && typeof voice.labels === 'object'
        ? Object.fromEntries(Object.entries(voice.labels).filter((entry): entry is [string, string] => typeof entry[1] === 'string'))
        : {}
      return [{
        id: voice.voice_id,
        name: voice.name,
        category: typeof voice.category === 'string' ? voice.category : 'personal',
        gender: voiceGender(voice.name, labels.gender),
        accent: voiceAccent(voice.name, labels.accent),
      }]
    })
    return Response.json({ voices }, { headers: { 'Cache-Control': 'no-store' } })
  } catch (error) {
    const timeout = error instanceof DOMException && error.name === 'TimeoutError'
    return Response.json({ error: timeout ? 'ElevenLabs took too long to load the voices.' : 'Aura could not reach ElevenLabs. Check the PC internet connection.' }, { status: timeout ? 504 : 502 })
  }
}
