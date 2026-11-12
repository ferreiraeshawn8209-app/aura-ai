import { elevenLabsKey, isSameOriginRequest, keyMissingResponse } from '../shared'
import { AUSTRIAN_VOICE_DESIGN_STYLES, AURA_VOICE_DESIGN_PREVIEW_TEXT, isAustrianVoiceDesignStyle } from '../../../voice-design-styles'

export const runtime = 'nodejs'

const VOICE_DESIGN_URL = 'https://api.elevenlabs.io/v1/text-to-voice/design'
const VOICE_SAVE_URL = 'https://api.elevenlabs.io/v1/text-to-voice'
const VOICE_ID_PATTERN = /^[A-Za-z0-9_-]{6,100}$/

function providerError(status: number, action: 'design' | 'save') {
  if (status === 401) return 'ElevenLabs rejected the saved API key.'
  if (status === 403) return 'The ElevenLabs key needs Voice Generation access.'
  if (status === 429) return 'ElevenLabs is busy or the account has reached its usage limit.'
  if (status === 422 && action === 'design') return 'ElevenLabs rejected the voice sample. Its voice-design text must be 100–1,000 characters; try again after checking the preview text.'
  return `ElevenLabs could not ${action === 'design' ? 'create the voice samples' : 'save the selected voice'} (${status}).`
}

export async function POST(request: Request) {
  if (!isSameOriginRequest(request, true)) {
    return Response.json({ error: 'Voice design requests must come from Aura.' }, { status: 403 })
  }
  const key = elevenLabsKey()
  if (!key) return keyMissingResponse()
  const contentLength = Number(request.headers.get('content-length') ?? 0)
  if (Number.isFinite(contentLength) && contentLength > 8_192) {
    return Response.json({ error: 'The voice design request is too large.' }, { status: 413 })
  }

  let payload: unknown
  try {
    payload = await request.json()
  } catch {
    return Response.json({ error: 'The voice design request was not valid JSON.' }, { status: 400 })
  }
  if (!payload || typeof payload !== 'object') {
    return Response.json({ error: 'Choose a voice design action.' }, { status: 400 })
  }
  const value = payload as { action?: unknown; generatedVoiceId?: unknown; index?: unknown; style?: unknown }
  const action = value.action
  if (action !== 'design' && action !== 'save') {
    return Response.json({ error: 'Choose sample generation or save a selected sample.' }, { status: 400 })
  }
  const style = value.style === undefined ? 'cinematic' : value.style
  if (!isAustrianVoiceDesignStyle(style)) {
    return Response.json({ error: 'Choose Cinematic deep, Warm conversational, or Raspy gravelly.' }, { status: 400 })
  }
  const voiceStyle = AUSTRIAN_VOICE_DESIGN_STYLES[style]
  const generatedVoiceId = typeof value.generatedVoiceId === 'string' ? value.generatedVoiceId.trim() : ''
  if (action === 'save' && (!VOICE_ID_PATTERN.test(generatedVoiceId) || ![1, 2, 3].includes(Number(value.index)))) {
    return Response.json({ error: 'Choose one of the generated voice samples.' }, { status: 400 })
  }

  try {
    const url = action === 'design' ? VOICE_DESIGN_URL : VOICE_SAVE_URL
    const body = action === 'design'
      ? { voice_description: voiceStyle.description, text: AURA_VOICE_DESIGN_PREVIEW_TEXT }
      : {
          voice_name: `${voiceStyle.voiceName} ${Number(value.index)}`,
          voice_description: voiceStyle.description,
          generated_voice_id: generatedVoiceId,
          labels: { gender: 'male', accent: 'Austrian German' },
        }
    const response = await fetch(url, {
      method: 'POST',
      headers: { 'xi-api-key': key, 'Content-Type': 'application/json' },
      body: JSON.stringify(body),
      cache: 'no-store',
      signal: AbortSignal.any([request.signal, AbortSignal.timeout(90_000)]),
    })
    if (!response.ok) {
      return Response.json({ error: providerError(response.status, action) }, { status: response.status })
    }
    const result = await response.json() as Record<string, unknown>
    if (action === 'save') {
      const voiceId = typeof result.voice_id === 'string' ? result.voice_id.trim() : ''
      if (!VOICE_ID_PATTERN.test(voiceId)) {
        return Response.json({ error: 'ElevenLabs did not return a usable saved voice ID.' }, { status: 502 })
      }
      return Response.json({ voiceId }, { headers: { 'Cache-Control': 'no-store' } })
    }

    const rawPreviews = Array.isArray(result.previews) ? result.previews : []
    const previews = rawPreviews.slice(0, 3).flatMap((preview, index) => {
      if (!preview || typeof preview !== 'object') return []
      const item = preview as { generated_voice_id?: unknown; audio_base_64?: unknown }
      if (typeof item.generated_voice_id !== 'string' || !VOICE_ID_PATTERN.test(item.generated_voice_id) ||
        typeof item.audio_base_64 !== 'string' || !item.audio_base_64.trim()) return []
      return [{ generatedVoiceId: item.generated_voice_id, audioBase64: item.audio_base_64, index: index + 1, style, styleLabel: voiceStyle.label }]
    })
    if (!previews.length) return Response.json({ error: 'ElevenLabs returned no playable voice samples.' }, { status: 502 })
    return Response.json({ previews }, { headers: { 'Cache-Control': 'no-store' } })
  } catch (error) {
    const timeout = error instanceof DOMException && error.name === 'TimeoutError'
    return Response.json(
      { error: timeout ? 'ElevenLabs took too long to create the samples.' : 'Aura could not reach ElevenLabs. Check the PC internet connection.' },
      { status: timeout ? 504 : 502 },
    )
  }
}
