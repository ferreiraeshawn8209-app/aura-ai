'use strict'

const { normalizeBaseUrl } = require('./settings.cjs')

const LOCAL_PROBE_TIMEOUT_MS = 2500
const CHAT_TIMEOUT_MS = 5 * 60 * 1000
const OPENROUTER_URL = 'https://openrouter.ai/api/v1'
const OLLAMA_CLOUD_URL = 'https://ollama.com'

class ProviderError extends Error {
  constructor(message, { code = 'provider_error', status = 0, retryable = false } = {}) {
    super(message)
    this.name = 'ProviderError'
    this.code = code
    this.status = status
    this.retryable = retryable
  }
}

function combinedSignal(timeoutMs, outer) {
  const timeout = AbortSignal.timeout(timeoutMs)
  return outer ? AbortSignal.any([outer, timeout]) : timeout
}

function isCancellation(error, signal) {
  return Boolean(signal?.aborted) || error?.name === 'AbortError'
}

function networkError(error, name, address) {
  if (error?.name === 'TimeoutError') {
    return new ProviderError(`${name} did not answer in time.`, { code: 'timeout', retryable: true })
  }
  const suffix = address ? ` at ${address}` : ''
  return new ProviderError(`Aura could not reach ${name}${suffix}.`, { code: 'unreachable', retryable: true })
}

/** Ollama needs `think: false` for Qwen 3, otherwise the reply starts with a reasoning block. */
function isQwen3(model) {
  return /^qwen3(?::|\.)/i.test(String(model ?? ''))
}

const MAX_MESSAGES = 80
const MAX_TOOL_ARGUMENTS = 4000
const MAX_TOOL_CALLS = 8

/** Model-supplied tool calls are capped and normalised to `{ id, name, arguments }` (JSON text). */
function normalizeToolCalls(calls) {
  if (!Array.isArray(calls)) return []
  const normalized = []
  for (const call of calls.slice(0, MAX_TOOL_CALLS)) {
    const name = String(call?.name ?? '').trim().slice(0, 80)
    if (!name) continue
    const raw = call?.arguments
    const text = typeof raw === 'string' ? raw : JSON.stringify(raw ?? {})
    normalized.push({
      id: String(call?.id ?? `call_${normalized.length}`).slice(0, 80),
      name,
      arguments: (text || '{}').slice(0, MAX_TOOL_ARGUMENTS),
    })
  }
  return normalized
}

function normalizeMessages(messages) {
  if (!Array.isArray(messages) || messages.length === 0) throw new ProviderError('There is nothing to send yet.')
  if (messages.length > MAX_MESSAGES) throw new ProviderError('This conversation is too long to send. Start a new one.')
  let total = 0
  const normalized = messages.map((message) => {
    const role = message?.role
    if (!['system', 'user', 'assistant', 'tool'].includes(role)) {
      throw new ProviderError('That message role is not valid.')
    }
    if (role === 'tool') {
      const toolName = String(message.toolName ?? '').trim().slice(0, 80)
      if (!toolName) throw new ProviderError('A tool result is missing the tool it belongs to.')
      const content = String(message.content ?? '').slice(0, 8000)
      total += content.length
      return { role, content, toolName, toolCallId: String(message.toolCallId ?? '').slice(0, 80) }
    }
    if (typeof message.content !== 'string') throw new ProviderError('The message is empty.')
    const toolCalls = role === 'assistant' ? normalizeToolCalls(message.toolCalls) : []
    const content = message.content.slice(0, 24_000)
    if (!content.trim() && !toolCalls.length) throw new ProviderError('The message is empty.')
    total += content.length
    return toolCalls.length ? { role, content, toolCalls } : { role, content }
  })
  if (total > 160_000) throw new ProviderError('This conversation is too large to send.')
  return normalized
}

/** Ollama wants tool arguments as an object and names the tool on each result. */
function toOllamaMessage(message) {
  if (message.role === 'tool') {
    return { role: 'tool', content: message.content, tool_name: message.toolName }
  }
  if (message.role === 'assistant' && message.toolCalls?.length) {
    return {
      role: 'assistant',
      content: message.content,
      tool_calls: message.toolCalls.map((call) => ({
        function: { name: call.name, arguments: parseArgumentsObject(call.arguments) },
      })),
    }
  }
  return { role: message.role, content: message.content }
}

/** OpenAI-compatible APIs want JSON text for arguments and an id on each result. */
function toOpenAiMessage(message) {
  if (message.role === 'tool') {
    return {
      role: 'tool',
      tool_call_id: message.toolCallId || message.toolName,
      content: message.content,
    }
  }
  if (message.role === 'assistant' && message.toolCalls?.length) {
    return {
      role: 'assistant',
      content: message.content || null,
      tool_calls: message.toolCalls.map((call) => ({
        id: call.id || `call_${call.name}`,
        type: 'function',
        function: { name: call.name, arguments: call.arguments || '{}' },
      })),
    }
  }
  return { role: message.role, content: message.content }
}

function parseArgumentsObject(text) {
  try {
    const value = JSON.parse(text || '{}')
    return value && typeof value === 'object' && !Array.isArray(value) ? value : {}
  } catch {
    return {}
  }
}

/** Reads a streaming body line by line; a thrown error inside [onLine] stops the stream. */
async function readLines(response, onLine) {
  if (!response.body) throw new ProviderError('The provider opened no response stream.')
  const reader = response.body.getReader()
  const decoder = new TextDecoder()
  let buffer = ''
  try {
    for (;;) {
      const { done, value } = await reader.read()
      if (done) break
      buffer += decoder.decode(value, { stream: true })
      let index = buffer.indexOf('\n')
      while (index >= 0) {
        const line = buffer.slice(0, index).trim()
        buffer = buffer.slice(index + 1)
        if (line) onLine(line)
        index = buffer.indexOf('\n')
      }
    }
    buffer += decoder.decode()
    if (buffer.trim()) onLine(buffer.trim())
  } finally {
    reader.releaseLock?.()
  }
}

async function probeOllama(baseUrl, timeoutMs = LOCAL_PROBE_TIMEOUT_MS) {
  const started = Date.now()
  const address = normalizeBaseUrl(baseUrl, 'http://127.0.0.1:11434')
  try {
    const response = await fetch(`${address}/api/tags`, { signal: AbortSignal.timeout(timeoutMs) })
    const latencyMs = Date.now() - started
    if (!response.ok) {
      return { reachable: false, latencyMs, error: `Ollama returned ${response.status}.`, models: [] }
    }
    const data = await response.json()
    const models = Array.isArray(data?.models)
      ? data.models.map((model) => model?.name).filter((name) => typeof name === 'string' && name)
      : []
    return { reachable: true, latencyMs, models, error: '' }
  } catch (error) {
    return {
      reachable: false,
      latencyMs: Date.now() - started,
      models: [],
      error: networkError(error, 'Ollama', address).message,
    }
  }
}

async function listOllamaModels(baseUrl) {
  const probe = await probeOllama(baseUrl, 4000)
  if (!probe.reachable) throw new ProviderError(probe.error)
  return probe.models
}

/**
 * Pulls one model through Ollama's own downloader.
 *
 * The reply is NDJSON: a status line per phase, then byte counts while layers download, and
 * `status: "success"` at the end. Progress is passed to the caller so the UI can show a bar; a
 * stream that ends without that final line is reported as incomplete rather than as success.
 */
async function pullOllamaModel({ baseUrl, model, onProgress = () => {}, signal, timeoutMs = 60 * 60 * 1000 }) {
  const address = normalizeBaseUrl(baseUrl, 'http://127.0.0.1:11434')
  const name = String(model ?? '').trim()
  if (!name) throw new ProviderError('Choose a model to pull first.')
  let response
  try {
    response = await fetch(`${address}/api/pull`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ model: name, stream: true }),
      signal: combinedSignal(timeoutMs, signal),
    })
  } catch (error) {
    if (isCancellation(error, signal)) throw error
    throw networkError(error, 'Ollama', address)
  }
  if (!response.ok) {
    const detail = (await response.text().catch(() => '')).slice(0, 300)
    throw new ProviderError(detail || `Ollama returned ${response.status}.`, {
      status: response.status,
      code: response.status === 404 ? 'model_missing' : 'ollama_error',
    })
  }
  let finalStatus = ''
  await readLines(response, (line) => {
    let payload
    try {
      payload = JSON.parse(line)
    } catch {
      return
    }
    if (payload?.error) throw new ProviderError(String(payload.error).slice(0, 300), { code: 'ollama_error' })
    if (typeof payload?.status === 'string') finalStatus = payload.status
    onProgress({
      status: String(payload?.status ?? ''),
      completed: Number(payload?.completed) || 0,
      total: Number(payload?.total) || 0,
    })
  })
  if (finalStatus !== 'success') {
    throw new ProviderError('The model pull stopped before it finished. Check Ollama and try again.', {
      code: 'pull_incomplete',
    })
  }
  return { model: name, status: 'success' }
}

function cloudConfig(settings, vault) {
  if (settings.cloudProvider === 'ollama-cloud') {
    const apiKey = vault.get('ollamaCloud.apiKey')
    const model = settings.ollamaCloudModel
    return {
      provider: 'ollama-cloud',
      model,
      apiKey,
      ready: Boolean(apiKey && model),
      missing: !apiKey
        ? 'Add an Ollama Cloud API key in Settings.'
        : !model
          ? 'Choose an Ollama Cloud model in Settings.'
          : '',
    }
  }
  const apiKey = vault.get('openrouter.apiKey')
  const model = settings.cloudModel
  return {
    provider: 'openrouter',
    model,
    apiKey,
    ready: Boolean(apiKey && model),
    missing: !apiKey ? 'Add an OpenRouter API key in Settings.' : !model ? 'Choose an OpenRouter model in Settings.' : '',
  }
}

/**
 * Ollama's chat endpoint streams newline-delimited JSON. The local server and Ollama Cloud share
 * the format and differ only in address, auth and error wording, so they share one reader.
 */
async function streamOllamaChat({
  url,
  headers,
  model,
  messages,
  tools = [],
  onDelta,
  signal,
  timeoutMs = CHAT_TIMEOUT_MS,
  name,
  address = '',
  think = false,
  emptyMessage,
  httpError,
}) {
  let response
  try {
    response = await fetch(url, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', ...headers },
      body: JSON.stringify({
        model,
        messages: messages.map(toOllamaMessage),
        stream: true,
        ...(think ? { think: false } : {}),
        ...(tools.length ? { tools } : {}),
      }),
      signal: combinedSignal(timeoutMs, signal),
    })
  } catch (error) {
    if (isCancellation(error, signal)) throw error
    throw networkError(error, name, address)
  }
  if (!response.ok) {
    const detail = (await response.text().catch(() => '')).slice(0, 300)
    throw httpError(response.status, detail)
  }
  let text = ''
  let usage = null
  const toolCalls = []
  await readLines(response, (line) => {
    let payload
    try {
      payload = JSON.parse(line)
    } catch {
      return
    }
    if (payload?.error) throw new ProviderError(String(payload.error).slice(0, 300), { code: 'ollama_error' })
    const delta = payload?.message?.content
    if (typeof delta === 'string' && delta) {
      text += delta
      onDelta(delta)
    }
    if (Array.isArray(payload?.message?.tool_calls)) {
      for (const call of normalizeToolCalls(
        payload.message.tool_calls.map((entry) => ({
          id: entry?.id,
          name: entry?.function?.name,
          arguments: entry?.function?.arguments,
        })),
      )) {
        if (toolCalls.length < MAX_TOOL_CALLS) toolCalls.push(call)
      }
    }
    if (payload?.done) {
      usage = { promptTokens: payload.prompt_eval_count ?? null, completionTokens: payload.eval_count ?? null }
    }
  })
  if (!text.trim() && !toolCalls.length) throw new ProviderError(emptyMessage, { code: 'empty_reply' })
  return { text, usage, toolCalls }
}

function streamOllama({ baseUrl, model, messages, tools, onDelta, signal, timeoutMs }) {
  const address = normalizeBaseUrl(baseUrl, 'http://127.0.0.1:11434')
  return streamOllamaChat({
    url: `${address}/api/chat`,
    headers: {},
    model,
    messages,
    tools,
    onDelta,
    signal,
    timeoutMs,
    name: 'Ollama',
    address,
    think: isQwen3(model),
    emptyMessage: 'Ollama returned an empty reply. Check that the model is installed and ready.',
    httpError: (status, detail) =>
      new ProviderError(detail || `Ollama returned ${status}.`, {
        status,
        code: status === 404 ? 'model_missing' : 'ollama_error',
      }),
  })
}

function streamOllamaCloud({ apiKey, model, messages, tools, onDelta, signal, timeoutMs }) {
  return streamOllamaChat({
    url: `${OLLAMA_CLOUD_URL}/api/chat`,
    headers: { Authorization: `Bearer ${apiKey}` },
    model,
    messages,
    tools,
    onDelta,
    signal,
    timeoutMs,
    name: 'Ollama Cloud',
    emptyMessage: 'Ollama Cloud returned an empty reply.',
    httpError: (status, detail) =>
      new ProviderError(
        status === 401 || status === 403
          ? 'Ollama Cloud rejected the key. Check it in Settings.'
          : detail || `Ollama Cloud returned ${status}.`,
        { status, code: status === 401 ? 'auth' : 'ollama_cloud_error' },
      ),
  })
}

function openRouterError(status, detail) {
  if (status === 401 || status === 403) return 'OpenRouter rejected the key. Check it in Settings.'
  if (status === 402) return 'OpenRouter reports no remaining credits for this key.'
  if (status === 404) return 'That OpenRouter model is not available. Choose another model in Settings.'
  if (status === 429) return 'OpenRouter is rate limiting this key. Wait a moment and try again.'
  if (status >= 500) return 'OpenRouter is temporarily unavailable. Try again shortly.'
  return detail || `OpenRouter returned ${status}.`
}

async function streamOpenRouter({ apiKey, model, messages, tools = [], onDelta, signal, timeoutMs = 120_000 }) {
  let response
  try {
    response = await fetch(`${OPENROUTER_URL}/chat/completions`, {
      method: 'POST',
      headers: {
        Authorization: `Bearer ${apiKey}`,
        'Content-Type': 'application/json',
        'HTTP-Referer': 'https://aura.local',
        'X-Title': 'Aura T1000',
      },
      body: JSON.stringify({
        model,
        messages: messages.map(toOpenAiMessage),
        stream: true,
        ...(tools.length ? { tools } : {}),
      }),
      signal: combinedSignal(timeoutMs, signal),
    })
  } catch (error) {
    if (isCancellation(error, signal)) throw error
    throw networkError(error, 'OpenRouter')
  }
  if (!response.ok) {
    const detail = (await response.text().catch(() => '')).slice(0, 300)
    throw new ProviderError(openRouterError(response.status, detail), {
      status: response.status,
      code: response.status === 401 ? 'auth' : 'openrouter_error',
      retryable: response.status === 429 || response.status >= 500,
    })
  }
  let text = ''
  let usage = null
  // OpenAI-compatible streams send tool calls in fragments: id and name first, then JSON text.
  const partial = []
  await readLines(response, (line) => {
    if (!line.startsWith('data:')) return
    const data = line.slice(5).trim()
    if (!data || data === '[DONE]') return
    let payload
    try {
      payload = JSON.parse(data)
    } catch {
      return
    }
    if (payload?.error) {
      throw new ProviderError(String(payload.error.message ?? payload.error).slice(0, 300), { code: 'openrouter_error' })
    }
    const delta = payload?.choices?.[0]?.delta
    if (typeof delta?.content === 'string' && delta.content) {
      text += delta.content
      onDelta(delta.content)
    }
    if (Array.isArray(delta?.tool_calls)) {
      for (const part of delta.tool_calls) {
        const index = Number.isInteger(part?.index) ? part.index : partial.length
        if (index >= MAX_TOOL_CALLS) continue
        const slot = (partial[index] ??= { id: '', name: '', arguments: '' })
        if (part?.id) slot.id = String(part.id).slice(0, 80)
        if (part?.function?.name) slot.name = String(part.function.name).slice(0, 80)
        if (typeof part?.function?.arguments === 'string') {
          slot.arguments = (slot.arguments + part.function.arguments).slice(0, MAX_TOOL_ARGUMENTS)
        }
      }
    }
    if (payload?.usage) {
      usage = {
        promptTokens: payload.usage.prompt_tokens ?? null,
        completionTokens: payload.usage.completion_tokens ?? null,
      }
    }
  })
  const toolCalls = normalizeToolCalls(partial.filter(Boolean))
  if (!text.trim() && !toolCalls.length) {
    throw new ProviderError('OpenRouter returned an empty reply.', { code: 'empty_reply' })
  }
  return { text, usage, toolCalls }
}

/**
 * Route one conversation turn.
 *
 * Local Ollama is the default and the cheapest route. In `auto` mode a short probe decides whether
 * local is available; if it is not, or it fails before producing any text, the configured cloud
 * provider takes over. A stream that has already produced text is never retried on another
 * provider, because that would duplicate the answer on screen.
 */
async function chat({ settings, vault, messages, tools = [], onDelta = () => {}, onRoute = () => {}, signal, logger }) {
  const normalized = normalizeMessages(messages)
  const started = Date.now()
  const mode = settings.providerMode
  let emitted = false
  const emit = (delta) => {
    emitted = true
    onDelta(delta)
  }

  const runLocal = async () => {
    onRoute({ provider: 'ollama', model: settings.ollamaModel, reason: 'local Ollama' })
    const result = await streamOllama({
      baseUrl: settings.ollamaBaseUrl,
      model: settings.ollamaModel,
      messages: normalized,
      tools,
      onDelta: emit,
      signal,
    })
    return { ...result, provider: 'ollama', model: settings.ollamaModel, fellBack: false, routeReason: 'local Ollama' }
  }

  const runCloud = async (reason) => {
    const cloud = cloudConfig(settings, vault)
    if (!cloud.ready) {
      throw new ProviderError(cloud.missing || 'No cloud provider is configured.', { code: 'cloud_not_configured' })
    }
    onRoute({ provider: cloud.provider, model: cloud.model, reason })
    const result =
      cloud.provider === 'openrouter'
        ? await streamOpenRouter({ apiKey: cloud.apiKey, model: cloud.model, messages: normalized, tools, onDelta: emit, signal })
        : await streamOllamaCloud({ apiKey: cloud.apiKey, model: cloud.model, messages: normalized, tools, onDelta: emit, signal })
    return {
      ...result,
      provider: cloud.provider,
      model: cloud.model,
      fellBack: reason !== 'cloud selected',
      routeReason: reason,
    }
  }

  if (mode === 'local') {
    const result = await runLocal()
    return { ...result, latencyMs: Date.now() - started }
  }
  if (mode === 'cloud') {
    const result = await runCloud('cloud selected')
    return { ...result, latencyMs: Date.now() - started }
  }

  const probe = await probeOllama(settings.ollamaBaseUrl)
  if (probe.reachable) {
    try {
      const result = await runLocal()
      return { ...result, latencyMs: Date.now() - started }
    } catch (error) {
      if (isCancellation(error, signal) || emitted) throw error
      logger?.warn('Local Ollama failed; trying the cloud route.', { reason: error.message })
      const result = await runCloud(`local Ollama failed (${error.message})`)
      return { ...result, latencyMs: Date.now() - started }
    }
  }

  logger?.warn('Local Ollama is not reachable; trying the cloud route.', { reason: probe.error })
  try {
    const result = await runCloud('local Ollama is not reachable')
    return { ...result, latencyMs: Date.now() - started }
  } catch (error) {
    if (error?.code === 'cloud_not_configured') {
      throw new ProviderError(
        `Local Ollama is not reachable at ${normalizeBaseUrl(settings.ollamaBaseUrl, 'http://127.0.0.1:11434')} ` +
          'and no cloud provider is configured. Start Ollama, or add a cloud key in Settings.',
        { code: 'no_route', retryable: true },
      )
    }
    throw error
  }
}

async function listCloudModels({ settings, vault }) {
  if (settings.cloudProvider === 'ollama-cloud') {
    const apiKey = vault.get('ollamaCloud.apiKey')
    if (!apiKey) throw new ProviderError('Add an Ollama Cloud API key in Settings.')
    const response = await fetch(`${OLLAMA_CLOUD_URL}/api/tags`, {
      headers: { Authorization: `Bearer ${apiKey}` },
      signal: AbortSignal.timeout(15_000),
    })
    if (!response.ok) throw new ProviderError(`Ollama Cloud returned ${response.status}.`)
    const data = await response.json()
    return (data?.models ?? []).map((model) => model?.name).filter(Boolean)
  }
  const response = await fetch(`${OPENROUTER_URL}/models`, { signal: AbortSignal.timeout(15_000) })
  if (!response.ok) throw new ProviderError(`OpenRouter returned ${response.status}.`)
  const data = await response.json()
  return (data?.data ?? []).map((model) => model?.id).filter(Boolean).sort()
}

/** Health checks for the Dashboard and Diagnostics screens. */
async function testProviders({ settings, vault, elevenLabs }) {
  const local = await probeOllama(settings.ollamaBaseUrl)
  const cloud = cloudConfig(settings, vault)
  const results = {
    local: {
      ok: local.reachable,
      latencyMs: local.latencyMs,
      detail: local.reachable
        ? `${local.models.length} model${local.models.length === 1 ? '' : 's'} available`
        : local.error,
      models: local.models.slice(0, 40),
    },
    cloud: {
      ok: Boolean(cloud.ready),
      provider: cloud.provider,
      model: cloud.model,
      detail: cloud.ready ? `Key saved for ${cloud.provider}` : cloud.missing,
    },
    voice: {
      ok: Boolean(elevenLabs?.configured),
      detail: elevenLabs?.configured ? 'ElevenLabs key saved' : 'Using the Windows system voice',
    },
  }
  return results
}

module.exports = {
  ProviderError,
  chat,
  cloudConfig,
  probeOllama,
  listOllamaModels,
  pullOllamaModel,
  listCloudModels,
  testProviders,
  normalizeMessages,
  normalizeToolCalls,
  isQwen3,
  MAX_MESSAGES,
}
