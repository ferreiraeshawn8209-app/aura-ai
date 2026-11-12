import { updateLocalEnvValue } from '../../local-env-store'
import { elevenLabsKey, isLocalSettingsRequest, isSameOriginRequest } from '../shared'

export const runtime = 'nodejs'

export async function GET(request: Request) {
  if (!isSameOriginRequest(request)) {
    return Response.json({ error: 'Voice settings can only be checked from Aura.' }, { status: 403 })
  }
  return Response.json({ configured: Boolean(elevenLabsKey()) }, {
    headers: { 'Cache-Control': 'no-store' },
  })
}

export async function POST(request: Request) {
  if (!isLocalSettingsRequest(request)) {
    return Response.json({ error: 'Manage the ElevenLabs key from Aura on this PC.' }, { status: 403 })
  }
  const contentLength = Number(request.headers.get('content-length') ?? 0)
  if (Number.isFinite(contentLength) && contentLength > 8_192) {
    return Response.json({ error: 'That key is too long.' }, { status: 413 })
  }

  let payload: unknown
  try {
    payload = await request.json()
  } catch {
    return Response.json({ error: 'The key was not sent in a valid format.' }, { status: 400 })
  }
  const key = payload && typeof payload === 'object' && 'key' in payload && typeof payload.key === 'string'
    ? payload.key.trim()
    : ''
  if (key.length < 16 || key.length > 2_048 || /[\r\n\u0000]/.test(key)) {
    return Response.json({ error: 'Paste a valid ElevenLabs API key.' }, { status: 400 })
  }

  try {
    await updateLocalEnvValue('ELEVENLABS_API_KEY', key)
    process.env.ELEVENLABS_API_KEY = key
    return Response.json({ configured: true }, { headers: { 'Cache-Control': 'no-store' } })
  } catch {
    return Response.json({ error: 'Aura could not save the key in its private local settings file.' }, { status: 500 })
  }
}

export async function DELETE(request: Request) {
  if (!isLocalSettingsRequest(request)) {
    return Response.json({ error: 'Manage the ElevenLabs key from Aura on this PC.' }, { status: 403 })
  }
  try {
    await updateLocalEnvValue('ELEVENLABS_API_KEY', null)
    delete process.env.ELEVENLABS_API_KEY
    return Response.json({ configured: false }, { headers: { 'Cache-Control': 'no-store' } })
  } catch {
    return Response.json({ error: 'Aura could not remove the saved key.' }, { status: 500 })
  }
}
