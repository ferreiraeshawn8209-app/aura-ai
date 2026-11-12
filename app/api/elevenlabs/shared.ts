import { isEquivalentLoopbackOrigin } from '../local-origin'

export function isSameOriginRequest(request: Request, requireOrigin = false) {
  const origin = request.headers.get('origin')
  const fetchSite = request.headers.get('sec-fetch-site')
  return (!requireOrigin || origin !== null) &&
    (!origin || origin === new URL(request.url).origin || isEquivalentLoopbackOrigin(request.url, origin)) &&
    (!fetchSite || fetchSite === 'same-origin' || fetchSite === 'none')
}

export function isLocalSettingsRequest(request: Request) {
  const url = new URL(request.url)
  const rawHost = request.headers.get('host')?.replace(/:\d+$/, '').replace(/^\[(.*)\]$/, '$1') ?? url.hostname
  const host = rawHost.toLowerCase()
  return (host === 'localhost' || host === '127.0.0.1' || host === '::1') && isSameOriginRequest(request, true)
}

export function elevenLabsKey() {
  return process.env.ELEVENLABS_API_KEY?.trim() || ''
}

export function keyMissingResponse() {
  return Response.json({ error: 'Add your ElevenLabs key in Aura Settings on this PC.' }, { status: 401 })
}
