'use strict'

const ELEVENLABS_API = 'https://api.elevenlabs.io/v1'
const MAX_TEXT_LENGTH = 5000
const VOICE_ID_PATTERN = /^[A-Za-z0-9_-]{6,100}$/

class ElevenLabsError extends Error {
  constructor(message, { status = 0, code = 'elevenlabs_error' } = {}) {
    super(message)
    this.name = 'ElevenLabsError'
    this.status = status
    this.code = code
  }
}

function clampSpeed(value) {
  const speed = typeof value === 'number' ? value : Number(value)
  if (!Number.isFinite(speed)) return 1
  return Math.min(1.2, Math.max(0.7, speed))
}

/** Mirrors the existing Aura route: the same model, format, limits and error wording. */
function buildSpeechRequest({ text, voiceId, speed = 1 }) {
  if (typeof text !== 'string' || !text.trim()) throw new ElevenLabsError('There is nothing to speak.')
  if (text.length > MAX_TEXT_LENGTH) throw new ElevenLabsError('That reply is too long for ElevenLabs.')
  if (!VOICE_ID_PATTERN.test(String(voiceId ?? ''))) {
    throw new ElevenLabsError('Choose one of your ElevenLabs voices in Settings.')
  }
  return {
    url: `${ELEVENLABS_API}/text-to-speech/${encodeURIComponent(voiceId)}?output_format=mp3_44100_128`,
    body: {
      text: text.trim(),
      model_id: 'eleven_flash_v2_5',
      voice_settings: { speed: clampSpeed(speed) },
    },
  }
}

async function listVoices(apiKey) {
  if (!apiKey) throw new ElevenLabsError('Add your ElevenLabs API key in Settings.')
  let response
  try {
    response = await fetch(`${ELEVENLABS_API}/voices`, {
      headers: { 'xi-api-key': apiKey },
      signal: AbortSignal.timeout(20_000),
    })
  } catch (error) {
    throw new ElevenLabsError(
      error?.name === 'TimeoutError' ? 'ElevenLabs did not answer in time.' : 'Aura could not reach ElevenLabs.',
    )
  }
  if (!response.ok) {
    throw new ElevenLabsError(
      response.status === 401 || response.status === 403
        ? 'ElevenLabs rejected the key or it needs Voice Generation access.'
        : `ElevenLabs could not list voices (${response.status}).`,
      { status: response.status },
    )
  }
  const data = await response.json()
  return (data?.voices ?? [])
    .filter((voice) => typeof voice?.voice_id === 'string')
    .map((voice) => ({
      id: voice.voice_id,
      name: typeof voice.name === 'string' ? voice.name : voice.voice_id,
      category: typeof voice.category === 'string' ? voice.category : '',
    }))
}

async function synthesize({ apiKey, text, voiceId, speed }) {
  if (!apiKey) throw new ElevenLabsError('Add your ElevenLabs API key in Settings.')
  const request = buildSpeechRequest({ text, voiceId, speed })
  let response
  try {
    response = await fetch(request.url, {
      method: 'POST',
      headers: { 'xi-api-key': apiKey, 'Content-Type': 'application/json' },
      body: JSON.stringify(request.body),
      signal: AbortSignal.timeout(90_000),
    })
  } catch (error) {
    throw new ElevenLabsError(
      error?.name === 'TimeoutError'
        ? 'ElevenLabs took too long to create the voice reply.'
        : 'Aura could not reach ElevenLabs. Check the PC internet connection.',
    )
  }
  if (!response.ok) {
    const message =
      response.status === 401 || response.status === 403
        ? 'ElevenLabs rejected the key or it needs Voice Generation access.'
        : response.status === 404
          ? 'That voice is unavailable. Reload your ElevenLabs voices in Settings.'
          : response.status === 429
            ? 'ElevenLabs is busy or the account has reached its usage limit.'
            : `ElevenLabs could not create the voice reply (${response.status}).`
    throw new ElevenLabsError(message, { status: response.status })
  }
  const buffer = Buffer.from(await response.arrayBuffer())
  if (!buffer.length) throw new ElevenLabsError('ElevenLabs returned no audio.')
  return {
    mime: response.headers.get('content-type') || 'audio/mpeg',
    base64: buffer.toString('base64'),
    bytes: buffer.length,
  }
}

module.exports = { ElevenLabsError, buildSpeechRequest, listVoices, synthesize, clampSpeed, MAX_TEXT_LENGTH }
