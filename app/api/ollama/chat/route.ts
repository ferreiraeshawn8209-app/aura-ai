import { getOllamaBaseUrl, getOllamaLanHost, isLocalOllamaRequest, parseOllamaPort } from '../base-url'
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

function parseChatPayload(payload: unknown): { model: string; messages: ChatMessage[]; options?: ChatOptions; ollamaPort?: 11434 | 11435; unloadAfterResponse?: boolean } | null {
  if (!payload || typeof payload !== 'object') return null
  const value = payload as { model?: unknown; messages?: unknown; options?: unknown; ollamaPort?: unknown; unloadAfterResponse?: unknown }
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
  const ollamaPort = value.ollamaPort === undefined ? undefined : parseOllamaPort(value.ollamaPort)
  if (value.ollamaPort !== undefined && ollamaPort === null) return null
  if (value.unloadAfterResponse !== undefined && typeof value.unloadAfterResponse !== 'boolean') return null
  return {
    model,
    messages,
    ...(options ? { options } : {}),
    ...(ollamaPort ? { ollamaPort } : {}),
    ...(value.unloadAfterResponse === true ? { unloadAfterResponse: true } : {}),
  }
}

export async function POST(request: Request) {
  if (!isLocalOllamaRequest(request)) {
    return Response.json({ error: 'Local model access is available only from Aura on this PC.' }, { status: 403 })
  }

  let payload: unknown
  try {
    payload = await request.json()
  } catch {
    return Response.json({ error: 'The local model request was not valid JSON.' }, { status: 400 })
  }

  const chat = parseChatPayload(payload)
  if (!chat) {
    return Response.json({ error: 'Choose a model and enter a valid chat message before sending.' }, { status: 400 })
  }

  try {
    const disableQwenThinking = /^qwen3(?::|\.)/i.test(chat.model)
    const lanHost = chat.ollamaPort === 11435 ? getOllamaLanHost(request) : undefined
    const response = await fetch(`${getOllamaBaseUrl(chat.ollamaPort, lanHost)}/api/chat`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        model: chat.model,
        messages: chat.messages,
        ...(chat.options ? { options: chat.options } : {}),
        ...(chat.unloadAfterResponse ? { keep_alive: 0 } : {}),
        ...(disableQwenThinking ? { think: false } : {}),
        stream: true,
      }),
      cache: 'no-store',
      signal: AbortSignal.any([request.signal, AbortSignal.timeout(5 * 60 * 1_000)]),
    })

    if (!response.ok) {
      const details = (await response.text()).slice(0, 240)
      return Response.json({ error: details || `Ollama returned ${response.status}.` }, { status: response.status })
    }
    if (!response.body) {
      return Response.json({ error: 'Ollama did not open a response stream.' }, { status: 502 })
    }

    return new Response(response.body, {
      status: 200,
      headers: {
        'Content-Type': 'application/x-ndjson; charset=utf-8',
        'Cache-Control': 'no-store, no-transform',
        'X-Content-Type-Options': 'nosniff',
      },
    })
  } catch {
    return Response.json({ error: `Ollama is not responding on port ${chat.ollamaPort ?? 11434} on this PC. Check that the server is running there.` }, { status: 503 })
  }
}
