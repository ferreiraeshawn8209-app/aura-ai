import { isIP } from 'node:net'
import { isSameOriginRequest } from '../elevenlabs/shared'

export const runtime = 'nodejs'

const OPENROUTER = 'https://openrouter.ai/api/v1'
const IMAGE_MODEL = 'google/gemini-3.1-flash-lite-image'
const VIDEO_MODEL = 'google/veo-3.1-lite'
const MAX_PROMPT_LENGTH = 2_000
const VIDEO_JOB_ID = /^[a-zA-Z0-9._:-]{1,200}$/

function apiKeyFrom(request: Request) {
  const configuredKey = process.env.OPENROUTER_API_KEY?.trim()
  if (configuredKey) return configuredKey
  const sessionKey = request.headers.get('authorization')?.replace(/^Bearer\s+/i, '').trim()
  return sessionKey && sessionKey.length <= 4_096 ? sessionKey : ''
}

function errorMessage(payload: unknown) {
  if (!payload || typeof payload !== 'object') return ''
  const error = (payload as { error?: unknown }).error
  if (typeof error === 'string') return error.slice(0, 400)
  if (error && typeof error === 'object' && typeof (error as { message?: unknown }).message === 'string') {
    return (error as { message: string }).message.slice(0, 400)
  }
  return ''
}

function validateImageUrl(value: unknown) {
  if (typeof value !== 'string' || !value.trim()) return null
  let url: URL
  try {
    url = new URL(value.trim())
  } catch {
    throw new Error('Use a public, directly accessible HTTPS image link.')
  }
  const host = url.hostname.toLowerCase()
  const ipHost = host.replace(/^\[|\]$/g, '')
  if (url.protocol !== 'https:' || url.username || url.password || !host.includes('.') ||
    host === 'localhost' || host.endsWith('.localhost') || host.endsWith('.local') || isIP(ipHost)) {
    throw new Error('Use a public internet HTTPS image link without a username or password.')
  }
  return url.toString()
}

async function openRouterJson(url: string, key: string, init: RequestInit) {
  const response = await fetch(url, {
    ...init,
    headers: { Authorization: `Bearer ${key}`, 'Content-Type': 'application/json', ...init.headers },
    cache: 'no-store',
    signal: AbortSignal.timeout(120_000),
  })
  const text = await response.text()
  let payload: unknown
  try { payload = JSON.parse(text) as unknown } catch { payload = null }
  if (!response.ok) {
    return Response.json(
      { error: errorMessage(payload) || `OpenRouter returned ${response.status}. Check the model and account credits.` },
      { status: response.status },
    )
  }
  return Response.json(payload, { status: response.status, headers: { 'Cache-Control': 'no-store' } })
}

export async function POST(request: Request) {
  if (!isSameOriginRequest(request)) {
    return Response.json({ error: 'Media requests must come from Aura.' }, { status: 403 })
  }
  const key = apiKeyFrom(request)
  if (!key) return Response.json({ error: 'Add your OpenRouter API key in Aura Settings on this PC.' }, { status: 401 })
  const contentLength = Number(request.headers.get('content-length') ?? 0)
  if (Number.isFinite(contentLength) && contentLength > 32_000) {
    return Response.json({ error: 'The creation request is too large.' }, { status: 413 })
  }

  let payload: unknown
  try { payload = await request.json() } catch {
    return Response.json({ error: 'The creation request was not valid JSON.' }, { status: 400 })
  }
  if (!payload || typeof payload !== 'object') return Response.json({ error: 'Choose an image or video creation action.' }, { status: 400 })
  const body = payload as { action?: unknown; prompt?: unknown; duration?: unknown; firstFrameImageUrl?: unknown }
  if (typeof body.prompt !== 'string' || !body.prompt.trim() || body.prompt.length > MAX_PROMPT_LENGTH) {
    return Response.json({ error: 'Enter a description up to 2,000 characters.' }, { status: 400 })
  }

  try {
    if (body.action === 'image') {
      return await openRouterJson(`${OPENROUTER}/images`, key, {
        method: 'POST',
        body: JSON.stringify({ model: IMAGE_MODEL, prompt: body.prompt.trim() }),
      })
    }
    if (body.action !== 'video') {
      return Response.json({ error: 'Choose image or video creation.' }, { status: 400 })
    }
    const duration = body.duration === undefined ? 4 : Number(body.duration)
    if (![4, 6, 8].includes(duration)) return Response.json({ error: 'Choose a 4-, 6-, or 8-second clip.' }, { status: 400 })
    const frameUrl = validateImageUrl(body.firstFrameImageUrl)
    const videoBody: Record<string, unknown> = {
      model: VIDEO_MODEL,
      prompt: body.prompt.trim(),
      duration,
      resolution: '720p',
      aspect_ratio: '16:9',
      generate_audio: false,
    }
    if (frameUrl) {
      videoBody.frame_images = [{
        type: 'image_url',
        image_url: { url: frameUrl },
        frame_type: 'first_frame',
      }]
    }
    return await openRouterJson(`${OPENROUTER}/videos`, key, { method: 'POST', body: JSON.stringify(videoBody) })
  } catch (error) {
    return Response.json({ error: error instanceof Error ? error.message : 'Aura could not reach OpenRouter.' }, { status: 400 })
  }
}

export async function GET(request: Request) {
  if (!isSameOriginRequest(request)) {
    return Response.json({ error: 'Media requests must come from Aura.' }, { status: 403 })
  }
  const key = apiKeyFrom(request)
  if (!key) return Response.json({ error: 'Add your OpenRouter API key in Aura Settings on this PC.' }, { status: 401 })
  const url = new URL(request.url)
  const jobId = url.searchParams.get('jobId') ?? ''
  if (!VIDEO_JOB_ID.test(jobId)) return Response.json({ error: 'The video job ID is invalid.' }, { status: 400 })
  const wantsContent = url.searchParams.get('content') === '1'

  try {
    const endpoint = `${OPENROUTER}/videos/${encodeURIComponent(jobId)}${wantsContent ? '/content' : ''}`
    const response = await fetch(endpoint, {
      headers: { Authorization: `Bearer ${key}`, Accept: wantsContent ? 'video/mp4' : 'application/json' },
      cache: 'no-store',
      signal: AbortSignal.timeout(120_000),
    })
    if (!response.ok) {
      const text = await response.text()
      let payload: unknown
      try { payload = JSON.parse(text) as unknown } catch { payload = null }
      return Response.json({ error: errorMessage(payload) || `OpenRouter returned ${response.status}.` }, { status: response.status })
    }
    if (wantsContent) {
      if (!response.body) return Response.json({ error: 'OpenRouter returned an empty video.' }, { status: 502 })
      return new Response(response.body, {
        headers: {
          'Content-Type': response.headers.get('content-type')?.startsWith('video/') ? response.headers.get('content-type')! : 'video/mp4',
          'Cache-Control': 'no-store',
          'X-Content-Type-Options': 'nosniff',
        },
      })
    }
    const payload = await response.json() as unknown
    return Response.json(payload, { headers: { 'Cache-Control': 'no-store' } })
  } catch (error) {
    return Response.json({ error: error instanceof Error ? error.message : 'Aura could not reach OpenRouter.' }, { status: 502 })
  }
}
