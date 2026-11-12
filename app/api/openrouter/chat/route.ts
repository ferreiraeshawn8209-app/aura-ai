import { isSameOriginRequest } from '../../elevenlabs/shared'

export const runtime = 'nodejs'

const OPENROUTER_CHAT_URL = 'https://openrouter.ai/api/v1/chat/completions'
const MAX_BODY_BYTES = 128_000

function responseError(payload: unknown, status: number) {
  const error = payload && typeof payload === 'object' ? (payload as { error?: unknown }).error : null
  const message = typeof error === 'string'
    ? error
    : error && typeof error === 'object' && typeof (error as { message?: unknown }).message === 'string'
      ? (error as { message: string }).message
      : `OpenRouter returned ${status}.`
  return Response.json({ error: message.slice(0, 400) }, { status })
}

export async function POST(request: Request) {
  if (!isSameOriginRequest(request, true)) return Response.json({ error: 'AI requests must come from Aura.' }, { status: 403 })
  const contentLength = Number(request.headers.get('content-length') ?? 0)
  if (Number.isFinite(contentLength) && contentLength > MAX_BODY_BYTES) return Response.json({ error: 'This request is too large.' }, { status: 413 })
  const serverKey = process.env.OPENROUTER_API_KEY?.trim() ?? ''
  const sessionKey = request.headers.get('authorization')?.replace(/^Bearer\s+/i, '').trim() ?? ''
  const key = serverKey || sessionKey
  if (!key || key.length > 4_096) return Response.json({ error: 'Add your OpenRouter API key in Aura Settings.' }, { status: 401 })

  let payload: unknown
  try { payload = await request.json() } catch {
    return Response.json({ error: 'The chat request was not valid JSON.' }, { status: 400 })
  }
  if (!payload || typeof payload !== 'object' || Array.isArray(payload)) return Response.json({ error: 'The chat request was invalid.' }, { status: 400 })
  const body = payload as { model?: unknown; messages?: unknown; stream?: unknown }
  if (typeof body.model !== 'string' || !body.model.trim() || body.model.length > 180 || !Array.isArray(body.messages) || !body.messages.length || body.messages.length > 45) {
    return Response.json({ error: 'Choose a model and provide a valid conversation.' }, { status: 400 })
  }
  const encodedBody = JSON.stringify(payload)
  if (Buffer.byteLength(encodedBody, 'utf8') > MAX_BODY_BYTES) return Response.json({ error: 'This request is too large.' }, { status: 413 })

  try {
    const upstream = await fetch(OPENROUTER_CHAT_URL, {
      method: 'POST',
      headers: {
        Authorization: `Bearer ${key}`,
        'Content-Type': 'application/json',
        'HTTP-Referer': new URL(request.url).origin,
        'X-Title': 'Aura AI',
      },
      body: encodedBody,
      cache: 'no-store',
      signal: AbortSignal.any([request.signal, AbortSignal.timeout(120_000)]),
    })
    if (!upstream.ok) {
      const text = await upstream.text()
      let error: unknown
      try { error = JSON.parse(text) as unknown } catch { error = null }
      return responseError(error, upstream.status)
    }
    if (!upstream.body) return Response.json({ error: 'OpenRouter returned no response.' }, { status: 502 })
    return new Response(upstream.body, {
      status: upstream.status,
      headers: {
        'Content-Type': upstream.headers.get('content-type') ?? 'application/json; charset=utf-8',
        'Cache-Control': 'no-store, no-transform',
        'X-Content-Type-Options': 'nosniff',
      },
    })
  } catch (error) {
    const timeout = error instanceof DOMException && error.name === 'TimeoutError'
    return Response.json({ error: timeout ? 'OpenRouter took too long to answer.' : 'Aura could not reach OpenRouter.' }, { status: timeout ? 504 : 502 })
  }
}
