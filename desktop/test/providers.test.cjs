'use strict'

const assert = require('node:assert/strict')
const test = require('node:test')
const { chat, probeOllama, normalizeMessages, isQwen3, ProviderError } = require('../electron/providers.cjs')

const SETTINGS = {
  providerMode: 'auto',
  cloudProvider: 'openrouter',
  ollamaBaseUrl: 'http://127.0.0.1:11434',
  ollamaModel: 'qwen3:1.7b',
  cloudModel: 'openrouter/auto',
  ollamaCloudModel: '',
}

const VAULT_WITH_KEY = { get: (name) => (name === 'openrouter.apiKey' ? 'sk-test-0123456789abcdef' : '') }
const VAULT_EMPTY = { get: () => '' }
const MESSAGES = [{ role: 'user', content: 'Hello' }]

const originalFetch = globalThis.fetch

function jsonResponse(body, status = 200) {
  return new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } })
}

function streamResponse(chunks) {
  const encoder = new TextEncoder()
  return new Response(
    new ReadableStream({
      start(controller) {
        for (const chunk of chunks) controller.enqueue(encoder.encode(chunk))
        controller.close()
      },
    }),
    { status: 200 },
  )
}

function ndjson(...payloads) {
  return streamResponse(payloads.map((payload) => `${JSON.stringify(payload)}\n`))
}

function sse(...payloads) {
  return streamResponse(payloads.map((payload) => `data: ${JSON.stringify(payload)}\n`).concat('data: [DONE]\n'))
}

/** Installs a fetch stub for one test and always restores the real one. */
async function withFetch(stub, run) {
  globalThis.fetch = stub
  try {
    return await run()
  } finally {
    globalThis.fetch = originalFetch
  }
}

test('a reachable local model answers and the cloud is never called', async () => {
  const calls = []
  await withFetch(
    async (url, init) => {
      calls.push(String(url))
      if (String(url).endsWith('/api/tags')) return jsonResponse({ models: [{ name: 'qwen3:1.7b' }] })
      const body = JSON.parse(init.body)
      assert.equal(body.think, false, 'Qwen 3 must be asked not to think')
      assert.equal(body.stream, true)
      return ndjson({ message: { content: 'Hi ' }, done: false }, { message: { content: 'there' }, done: true, prompt_eval_count: 4, eval_count: 2 })
    },
    async () => {
      const deltas = []
      const routes = []
      const result = await chat({
        settings: SETTINGS,
        vault: VAULT_EMPTY,
        messages: MESSAGES,
        onDelta: (delta) => deltas.push(delta),
        onRoute: (route) => routes.push(route.provider),
      })
      assert.equal(result.provider, 'ollama')
      assert.equal(result.model, 'qwen3:1.7b')
      assert.equal(result.text, 'Hi there')
      assert.equal(result.fellBack, false)
      assert.deepEqual(deltas, ['Hi ', 'there'])
      assert.deepEqual(routes, ['ollama'])
      assert.equal(result.usage.promptTokens, 4)
    },
  )
  assert.equal(calls.some((url) => url.includes('openrouter')), false)
})

test('automatic mode falls back to the cloud when local Ollama is not reachable', async () => {
  await withFetch(
    async (url) => {
      const target = String(url)
      if (target.endsWith('/api/tags')) throw new TypeError('fetch failed')
      if (target.includes('openrouter.ai')) {
        return sse({ choices: [{ delta: { content: 'Cloud ' } }] }, { choices: [{ delta: { content: 'answer' } }] })
      }
      throw new Error(`unexpected request: ${target}`)
    },
    async () => {
      const result = await chat({ settings: SETTINGS, vault: VAULT_WITH_KEY, messages: MESSAGES })
      assert.equal(result.provider, 'openrouter')
      assert.equal(result.text, 'Cloud answer')
      assert.equal(result.fellBack, true)
      assert.match(result.routeReason, /not reachable/)
    },
  )
})

test('a local failure before any text also falls back to the cloud', async () => {
  await withFetch(
    async (url) => {
      const target = String(url)
      if (target.endsWith('/api/tags')) return jsonResponse({ models: [{ name: 'qwen3:1.7b' }] })
      if (target.endsWith('/api/chat')) return new Response('model not found', { status: 404 })
      if (target.includes('openrouter.ai')) return sse({ choices: [{ delta: { content: 'Fallback' } }] })
      throw new Error(`unexpected request: ${target}`)
    },
    async () => {
      const result = await chat({ settings: SETTINGS, vault: VAULT_WITH_KEY, messages: MESSAGES })
      assert.equal(result.provider, 'openrouter')
      assert.equal(result.text, 'Fallback')
      assert.equal(result.fellBack, true)
    },
  )
})

test('a stream that already produced text is never retried on another provider', async () => {
  const calls = []
  await withFetch(
    async (url) => {
      const target = String(url)
      calls.push(target)
      if (target.endsWith('/api/tags')) return jsonResponse({ models: [{ name: 'qwen3:1.7b' }] })
      if (target.endsWith('/api/chat')) {
        return ndjson({ message: { content: 'Partial ' }, done: false }, { error: 'connection lost' })
      }
      throw new Error(`unexpected request: ${target}`)
    },
    async () => {
      await assert.rejects(
        () => chat({ settings: SETTINGS, vault: VAULT_WITH_KEY, messages: MESSAGES }),
        (error) => error instanceof ProviderError && /connection lost/.test(error.message),
      )
    },
  )
  assert.equal(calls.some((url) => url.includes('openrouter')), false)
})

test('local-only mode reports an unreachable model instead of using the cloud', async () => {
  await withFetch(
    async () => {
      throw new TypeError('fetch failed')
    },
    async () => {
      await assert.rejects(
        () => chat({ settings: { ...SETTINGS, providerMode: 'local' }, vault: VAULT_WITH_KEY, messages: MESSAGES }),
        /could not reach Ollama/,
      )
    },
  )
})

test('automatic mode without a cloud key explains that no route exists', async () => {
  await withFetch(
    async () => {
      throw new TypeError('fetch failed')
    },
    async () => {
      await assert.rejects(
        () => chat({ settings: SETTINGS, vault: VAULT_EMPTY, messages: MESSAGES }),
        /no cloud provider is configured/i,
      )
    },
  )
})

test('cloud-only mode never probes or calls Ollama', async () => {
  const calls = []
  await withFetch(
    async (url) => {
      calls.push(String(url))
      return sse({ choices: [{ delta: { content: 'Direct' } }] })
    },
    async () => {
      const result = await chat({ settings: { ...SETTINGS, providerMode: 'cloud' }, vault: VAULT_WITH_KEY, messages: MESSAGES })
      assert.equal(result.provider, 'openrouter')
      assert.equal(result.fellBack, false)
    },
  )
  assert.equal(calls.length, 1)
  assert.match(calls[0], /openrouter\.ai/)
})

test('probeOllama reports an unreachable model without throwing', async () => {
  await withFetch(
    async () => {
      throw new TypeError('fetch failed')
    },
    async () => {
      const probe = await probeOllama('http://127.0.0.1:11434')
      assert.equal(probe.reachable, false)
      assert.deepEqual(probe.models, [])
      assert.match(probe.error, /could not reach Ollama/)
    },
  )
})

test('Qwen 3 models are detected and messages are validated', () => {
  assert.equal(isQwen3('qwen3:1.7b'), true)
  assert.equal(isQwen3('Qwen3.5'), true)
  assert.equal(isQwen3('llama3.1:8b'), false)
  assert.equal(isQwen3(''), false)

  assert.equal(normalizeMessages([{ role: 'user', content: 'ok' }]).length, 1)
  assert.throws(() => normalizeMessages([]), /nothing to send/)
  assert.throws(() => normalizeMessages([{ role: 'tool', content: 'x' }]), /role is not valid/)
  assert.throws(() => normalizeMessages([{ role: 'user', content: '   ' }]), /empty/)
  const tooMany = Array.from({ length: 61 }, () => ({ role: 'user', content: 'x' }))
  assert.throws(() => normalizeMessages(tooMany), /too long/)
})
