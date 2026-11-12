import { isLocalSettingsRequest, isSameOriginRequest } from '../elevenlabs/shared'
import { updateLocalEnvValue } from '../local-env-store'

export const runtime = 'nodejs'

const OPENROUTER_KEY = 'OPENROUTER_API_KEY'
const OLLAMA_CLOUD_KEY = 'OLLAMA_CLOUD_API_KEY'

function configured() {
  return {
    openrouter: Boolean(process.env[OPENROUTER_KEY]?.trim()),
    ollamaCloud: Boolean(process.env[OLLAMA_CLOUD_KEY]?.trim()),
  }
}

function validKey(value: unknown): value is string {
  return typeof value === 'string' && value.trim().length >= 16 && value.trim().length <= 4_096 && !/[\r\n\u0000]/.test(value)
}

export async function GET(request: Request) {
  if (!isSameOriginRequest(request)) return Response.json({ error: 'Provider settings must be checked from Aura.' }, { status: 403 })
  return Response.json({ ...configured(), canSaveOnThisPc: isLocalSettingsRequest(request) }, {
    headers: { 'Cache-Control': 'no-store' },
  })
}

export async function POST(request: Request) {
  if (!isLocalSettingsRequest(request)) {
    return Response.json({ error: 'Keys can be saved on this PC only when Aura is opened at localhost.' }, { status: 403 })
  }
  const contentLength = Number(request.headers.get('content-length') ?? 0)
  if (Number.isFinite(contentLength) && contentLength > 12_000) return Response.json({ error: 'The provider settings are too large.' }, { status: 413 })

  let payload: unknown
  try { payload = await request.json() } catch {
    return Response.json({ error: 'Provider settings were not valid JSON.' }, { status: 400 })
  }
  if (!payload || typeof payload !== 'object' || Array.isArray(payload)) {
    return Response.json({ error: 'Enter a provider key before saving.' }, { status: 400 })
  }
  const body = payload as { openrouterKey?: unknown; ollamaCloudKey?: unknown }
  const updates: Array<[string, string]> = []
  if (body.openrouterKey !== undefined) {
    if (!validKey(body.openrouterKey)) return Response.json({ error: 'Enter a valid OpenRouter key.' }, { status: 400 })
    updates.push([OPENROUTER_KEY, body.openrouterKey.trim()])
  }
  if (body.ollamaCloudKey !== undefined) {
    if (!validKey(body.ollamaCloudKey)) return Response.json({ error: 'Enter a valid Ollama Cloud key.' }, { status: 400 })
    updates.push([OLLAMA_CLOUD_KEY, body.ollamaCloudKey.trim()])
  }
  if (!updates.length) return Response.json({ error: 'Enter a provider key before saving.' }, { status: 400 })

  try {
    for (const [name, key] of updates) await updateLocalEnvValue(name, key)
    for (const [name, key] of updates) process.env[name] = key
    return Response.json({ ...configured(), savedOnThisPc: true }, { headers: { 'Cache-Control': 'no-store' } })
  } catch {
    return Response.json({ error: 'Aura could not save the provider key in its private local settings file.' }, { status: 500 })
  }
}

export async function DELETE(request: Request) {
  if (!isLocalSettingsRequest(request)) return Response.json({ error: 'Keys can be removed from this PC only when Aura is opened at localhost.' }, { status: 403 })
  const provider = new URL(request.url).searchParams.get('provider')
  const name = provider === 'openrouter' ? OPENROUTER_KEY : provider === 'ollama-cloud' ? OLLAMA_CLOUD_KEY : null
  if (!name) return Response.json({ error: 'Choose OpenRouter or Ollama Cloud.' }, { status: 400 })
  try {
    await updateLocalEnvValue(name, null)
    delete process.env[name]
    return Response.json({ ...configured(), removed: provider }, { headers: { 'Cache-Control': 'no-store' } })
  } catch {
    return Response.json({ error: 'Aura could not remove that saved provider key.' }, { status: 500 })
  }
}
