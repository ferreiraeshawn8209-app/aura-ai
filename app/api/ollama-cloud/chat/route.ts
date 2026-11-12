const OLLAMA_CLOUD_CHAT_URL = 'https://ollama.com/api/chat'
const MAX_MESSAGES = 40
const MAX_MESSAGE_LENGTH = 12_000
const MAX_TOTAL_LENGTH = 60_000

type ChatMessage = { role: 'system' | 'user' | 'assistant'; content: string }
type ChatOptions = { num_ctx?: number; num_predict?: number }

function parseChatOptions(value: unknown): ChatOptions | null | undefined {
  if (value === undefined) return undefined
  if (!value || typeof value !== 'object' || Array.isArray(value)) return null
  const input = value as { num_ctx?: unknown; num_predict?: unknown }
  const options: ChatOptions = {}
  if (input.num_ctx !== undefined) {
    if (typeof input.num_ctx !== 'number' || !Number.isInteger(input.num_ctx) || input.num_ctx < 512 || input.num_ctx > 65_536) return null
    options.num_ctx = input.num_ctx
  }
  if (input.num_predict !== undefined) {
    if (typeof input.num_predict !== 'number' || !Number.isInteger(input.num_predict) || input.num_predict < 16 || input.num_predict > 8_192) return null
    options.num_predict = input.num_predict
  }
  return options
}

function sameOriginRequest(request: Request) {
  const host = request.headers.get('host')
  if (!host) return false
  const forwardedProtocol = request.headers.get('x-forwarded-proto')?.split(',')[0]?.trim()
  const protocol = forwardedProtocol || new URL(request.url).protocol.replace(/:$/, '')
  const origin = request.headers.get('origin')
  const fetchSite = request.headers.get('sec-fetch-site')
  return (!origin || origin === `${protocol}://${host}`) &&
    (!fetchSite || fetchSite === 'same-origin' || fetchSite === 'none')
}

function parseChatPayload(payload: unknown): { model: string; messages: ChatMessage[]; options?: ChatOptions } | null {
  if (!payload || typeof payload !== 'object') return null
  const value = payload as { model?: unknown; messages?: unknown; options?: unknown }
  if (typeof value.model !== 'string') return null
  const model = value.model.trim()
  if (!model || model.length > 180 || /[\u0000-\u001f]/.test(model)) return null
  if (!Array.isArray(value.messages) || value.messages.length === 0 || value.messages.length > MAX_MESSAGES) return null

  let totalLength = 0
  const messages: ChatMessage[] = []
  for (const item of value.messages) {
    if (!item || typeof item !== 'object') return null
    const message = item as { role?: unknown; content?: unknown }
    if (message.role !== 'system' && message.role !== 'user' && message.role !== 'assistant') return null
    if (typeof message.content !== 'string' || message.content.length > MAX_MESSAGE_LENGTH) return null
    totalLength += message.content.length
    if (totalLength > MAX_TOTAL_LENGTH) return null
    messages.push({ role: message.role, content: message.content })
  }

  const options = parseChatOptions(value.options)
  if (options === null) return null
  return { model, messages, ...(options ? { options } : {}) }
}

export async function POST(request: Request) {
  if (!sameOriginRequest(request)) {
    return Response.json({ error: 'Ollama Cloud requests must come from Aura.' }, { status: 403 })
  }

  const apiKey = process.env.OLLAMA_CLOUD_API_KEY?.trim() ||
    request.headers.get('authorization')?.replace(/^Bearer\s+/i, '').trim()
  if (!apiKey || apiKey.length > 4_096) {
    return Response.json({ error: 'Add your Ollama API key in Aura Settings.' }, { status: 401 })
  }
  const contentLength = Number(request.headers.get('content-length') ?? 0)
  if (Number.isFinite(contentLength) && contentLength > 128_000) {
    return Response.json({ error: 'This chat is too large. Start a new conversation and try again.' }, { status: 413 })
  }

  let payload: unknown
  try {
    payload = await request.json()
  } catch {
    return Response.json({ error: 'The Ollama Cloud request was not valid JSON.' }, { status: 400 })
  }

  const chat = parseChatPayload(payload)
  if (!chat) {
    return Response.json({ error: 'Choose a cloud model and enter a valid chat message before sending.' }, { status: 400 })
  }

  try {
    const response = await fetch(OLLAMA_CLOUD_CHAT_URL, {
      method: 'POST',
      headers: {
        Authorization: `Bearer ${apiKey}`,
        'Content-Type': 'application/json',
      },
      body: JSON.stringify({ ...chat, stream: true }),
      cache: 'no-store',
      signal: AbortSignal.any([request.signal, AbortSignal.timeout(5 * 60 * 1_000)]),
    })

    if (!response.ok) {
      const details = (await response.text()).slice(0, 400)
      return Response.json({ error: details || `Ollama Cloud returned ${response.status}.` }, { status: response.status })
    }
    if (!response.body) {
      return Response.json({ error: 'Ollama Cloud did not open a response stream.' }, { status: 502 })
    }

    return new Response(response.body, {
      status: 200,
      headers: {
        'Content-Type': 'application/x-ndjson; charset=utf-8',
        'Cache-Control': 'no-store, no-transform',
        'X-Content-Type-Options': 'nosniff',
      },
    })
  } catch (error) {
    if (error instanceof DOMException && error.name === 'TimeoutError') {
      return Response.json({ error: 'Ollama Cloud took too long to answer. Try again or choose another model.' }, { status: 504 })
    }
    return Response.json({ error: 'Aura could not reach Ollama Cloud. Check your internet connection and API key.' }, { status: 502 })
  }
}
