import { elevenLabsKey, isSameOriginRequest, keyMissingResponse } from '../shared'

export const runtime = 'nodejs'

const MAX_TEXT_LENGTH = 5_000
const VOICE_ID_PATTERN = /^[A-Za-z0-9_-]{6,100}$/

export async function POST(request: Request) {
  if (!isSameOriginRequest(request, true)) {
    return Response.json({ error: 'Voice requests must come from Aura.' }, { status: 403 })
  }
  const key = elevenLabsKey()
  if (!key) return keyMissingResponse()
  const contentLength = Number(request.headers.get('content-length') ?? 0)
  if (Number.isFinite(contentLength) && contentLength > 64_000) {
    return Response.json({ error: 'That voice reply is too long to send.' }, { status: 413 })
  }

  let payload: unknown
  try {
    payload = await request.json()
  } catch {
    return Response.json({ error: 'The voice request was not valid JSON.' }, { status: 400 })
  }
  const value = payload && typeof payload === 'object' ? payload as { text?: unknown; voiceId?: unknown; speed?: unknown } : {}
  const text = typeof value.text === 'string' ? value.text.trim() : ''
  const voiceId = typeof value.voiceId === 'string' ? value.voiceId.trim() : ''
  const speed = typeof value.speed === 'number' && Number.isFinite(value.speed)
    ? Math.min(1.2, Math.max(0.7, value.speed))
    : 1
  if (!text || text.length > MAX_TEXT_LENGTH || /[\u0000-\u0008\u000b\u000c\u000e-\u001f]/.test(text)) {
    return Response.json({ error: 'Enter a voice reply under 5,000 characters.' }, { status: 400 })
  }
  if (!VOICE_ID_PATTERN.test(voiceId)) {
    return Response.json({ error: 'Choose one of your ElevenLabs voices in Aura Settings.' }, { status: 400 })
  }

  try {
    const response = await fetch(`https://api.elevenlabs.io/v1/text-to-speech/${encodeURIComponent(voiceId)}?output_format=mp3_44100_128`, {
      method: 'POST',
      headers: { 'xi-api-key': key, 'Content-Type': 'application/json' },
      body: JSON.stringify({ text, model_id: 'eleven_flash_v2_5', voice_settings: { speed } }),
      cache: 'no-store',
      signal: AbortSignal.any([request.signal, AbortSignal.timeout(90_000)]),
    })
    if (!response.ok) {
      const error = response.status === 401 || response.status === 403
        ? 'ElevenLabs rejected the key or it needs Voice Generation access.'
        : response.status === 404
          ? 'That voice is unavailable. Reload your ElevenLabs voices in Aura Settings.'
          : response.status === 429
            ? 'ElevenLabs is busy or the account has reached its usage limit.'
            : `ElevenLabs could not create the voice reply (${response.status}).`
      return Response.json({ error }, { status: response.status })
    }
    if (!response.body) return Response.json({ error: 'ElevenLabs returned no audio.' }, { status: 502 })
    return new Response(response.body, {
      headers: {
        'Content-Type': response.headers.get('content-type') || 'audio/mpeg',
        'Cache-Control': 'no-store, no-transform',
        'X-Content-Type-Options': 'nosniff',
      },
    })
  } catch (error) {
    const timeout = error instanceof DOMException && error.name === 'TimeoutError'
    return Response.json({ error: timeout ? 'ElevenLabs took too long to create the voice reply.' : 'Aura could not reach ElevenLabs. Check the PC internet connection.' }, { status: timeout ? 504 : 502 })
  }
}
