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

function normalizeMessages(messages) {
  if (!Array.isArray(messages) || messages.length === 0) throw new ProviderError('There is nothing to send yet.')
  if (messages.length > 60) throw new ProviderError('This conversation is too long to send. Start a new one.')
  let total = 0
  return messages.map((message) => {
    const role = message?.role
    if (!['system', 'user', 'assistant'].includes(role)) throw new ProviderError('That message role is not valid.')
    if (typeof message.content !== 'string' || !message.content.trim()) throw new ProviderError('The message is empty.')
    const content = message.content.slice(0, 24_000)
    total += content.length
    return { role, content }
  }).map((message, index, all) => {
    if (index === all.length - 1 && total > 120_000) throw new ProviderError('This conversation is too large to send.')
    return message
  })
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

async function streamOllama({ baseUrl, model, messages, onDelta, signal, timeoutMs = CHAT_TIMEOUT_MS }) {
  const address = normalizeBaseUrl(baseUrl, 'http://127.0.0.1:11434')
  let response
  try {
    response = await fetch(`${address}/api/chat`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        model,
        messages,
        stream: true,
        ...(isQwen3(model) ? { think: false } : {}),
      }),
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
  let text = ''
  let usage = null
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
    if (payload?.done) {
      usage = {
        promptTokens: payload.prompt_eval_count ?? null,
        completionTokens: payload.eval_count ?? null,
      }
    }
  })
  if (!text.trim()) {
    throw new ProviderError('Ollama returned an empty reply. Check that the model is installed and ready.', {
      code: 'empty_reply',
    })
  }
  return { text, usage }
}

async function streamOllamaCloud({ apiKey, model, messages, onDelta, signal, timeoutMs = CHAT_TIMEOUT_MS }) {
  let response
  try {
    response = await fetch(`${OLLAMA_CLOUD_URL}/api/chat`, {
      method: 'POST',
      headers: { Authorization: `Bearer ${apiKey}`, 'Content-Type': 'application/json' },
      body: JSON.stringify({ model, messages, stream: true }),
      signal: combinedSignal(timeoutMs, signal),
    })
  } catch (error) {
    if (isCancellation(error, signal)) throw error
    throw networkError(error, 'Ollama Cloud')
  }
  if (!response.ok) {
    const detail = (await response.text().catch(() => '')).slice(0, 300)
    throw new ProviderError(
      response.status === 401 || response.status === 403
        ? 'Ollama Cloud rejected the key. Check it in Settings.'
        : detail || `Ollama Cloud returned ${response.status}.`,
      { status: response.status, code: response.status === 401 ? 'auth' : 'ollama_cloud_error' },
    )
  }
  let text = ''
  let usage = null
  await readLines(response, (line) => {
    let payload
    try {
      payload = JSON.parse(line)
    } catch {
      return
    }
    if (payload?.error) throw new ProviderError(String(payload.error).slice(0, 300), { code: 'ollama_cloud_error' })
    const delta = payload?.message?.content
    if (typeof delta === 'string' && delta) {
      text += delta
      onDelta(delta)
    }
    if (payload?.done) {
      usage = { promptTokens: payload.prompt_eval_count ?? null, completionTokens: payload.eval_count ?? null }
    }
  })
  if (!text.trim()) throw new ProviderError('Ollama Cloud returned an empty reply.', { code: 'empty_reply' })
  return { text, usage }
}

function openRouterError(status, detail) {
  if (status === 401 || status === 403) return 'OpenRouter rejected the key. Check it in Settings.'
  if (status === 402) return 'OpenRouter reports no remaining credits for this key.'
  if (status === 404) return 'That OpenRouter model is not available. Choose another model in Settings.'
  if (status === 429) return 'OpenRouter is rate limiting this key. Wait a moment and try again.'
  if (status >= 500) return 'OpenRouter is temporarily unavailable. Try again shortly.'
  return detail || `OpenRouter returned ${status}.`
}

async function streamOpenRouter({ apiKey, model, messages, onDelta, signal, timeoutMs = 120_000 }) {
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
      body: JSON.stringify({ model, messages, stream: true }),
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
    const delta = payload?.choices?.[0]?.delta?.content
    if (typeof delta === 'string' && delta) {
      text += delta
      onDelta(delta)
    }
    if (payload?.usage) {
      usage = {
        promptTokens: payload.usage.prompt_tokens ?? null,
        completionTokens: payload.usage.completion_tokens ?? null,
      }
    }
  })
  if (!text.trim()) throw new ProviderError('OpenRouter returned an empty reply.', { code: 'empty_reply' })
  return { text, usage }
}

/**
 * Route one conversation turn.
 *
 * Local Ollama is the default and the cheapest route. In `auto` mode a short probe decides whether
 * local is available; if it is not, or it fails before producing any text, the configured cloud
 * provider takes over. A stream that has already produced text is never retried on another
 * provider, because that would duplicate the answer on screen.
 */
async function chat({ settings, vault, messages, onDelta = () => {}, onRoute = () => {}, signal, logger }) {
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
        ? await streamOpenRouter({ apiKey: cloud.apiKey, model: cloud.model, messages: normalized, onDelta: emit, signal })
        : await streamOllamaCloud({ apiKey: cloud.apiKey, model: cloud.model, messages: normalized, onDelta: emit, signal })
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
  probeOllama,
  listOllamaModels,
  listCloudModels,
  testProviders,
  cloudConfig,
  streamOllama,
  streamOpenRouter,
  streamOllamaCloud,
  normalizeMessages,
  isQwen3,
  readLines,
}
