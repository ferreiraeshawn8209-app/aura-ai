'use strict'

const assert = require('node:assert/strict')
const test = require('node:test')
const {
  chat,
  probeOllama,
  pullOllamaModel,
  normalizeMessages,
  isQwen3,
  ProviderError,
  MAX_MESSAGES,
} = require('../electron/providers.cjs')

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

const TOOLS = [
  {
    type: 'function',
    function: { name: 'clock_now', description: 'Clock', parameters: { type: 'object', properties: {}, required: [] } },
  },
]

test('Ollama requests carry the tool definitions and return the calls', async () => {
  let body = null
  await withFetch(
    async (_url, init) => {
      body = JSON.parse(init.body)
      return ndjson(
        { message: { content: 'Checking. ' }, done: false },
        { message: { content: '', tool_calls: [{ function: { name: 'clock_now', arguments: {} } }] }, done: false },
        { message: { content: '' }, done: true, prompt_eval_count: 7, eval_count: 3 },
      )
    },
    async () => {
      const result = await chat({
        settings: { ...SETTINGS, providerMode: 'local' },
        vault: VAULT_EMPTY,
        messages: MESSAGES,
        tools: TOOLS,
      })
      assert.deepEqual(body.tools, TOOLS)
      assert.equal(result.text, 'Checking. ')
      assert.equal(result.toolCalls.length, 1)
      assert.equal(result.toolCalls[0].name, 'clock_now')
      assert.equal(result.toolCalls[0].arguments, '{}')
      assert.match(result.toolCalls[0].id, /^call_/)
    },
  )
})

test('a tool-only reply is not treated as an empty answer', async () => {
  await withFetch(
    async () =>
      ndjson({ message: { content: '', tool_calls: [{ function: { name: 'clock_now', arguments: {} } }] }, done: true }),
    async () => {
      const result = await chat({
        settings: { ...SETTINGS, providerMode: 'local' },
        vault: VAULT_EMPTY,
        messages: MESSAGES,
        tools: TOOLS,
      })
      assert.equal(result.text, '')
      assert.equal(result.toolCalls.length, 1)
    },
  )
})

test('OpenRouter tool-call fragments are assembled into one call', async () => {
  let body = null
  await withFetch(
    async (_url, init) => {
      body = JSON.parse(init.body)
      return sse(
        { choices: [{ delta: { content: '' } }] },
        {
          choices: [
            { delta: { tool_calls: [{ index: 0, id: 'call_abc', function: { name: 'notes_save', arguments: '{"text":' } }] } },
          ],
        },
        { choices: [{ delta: { tool_calls: [{ index: 0, function: { arguments: '"buy milk"}' } }] } }] },
      )
    },
    async () => {
      const result = await chat({
        settings: { ...SETTINGS, providerMode: 'cloud' },
        vault: VAULT_WITH_KEY,
        messages: MESSAGES,
        tools: TOOLS,
      })
      assert.deepEqual(body.tools, TOOLS)
      assert.equal(result.toolCalls.length, 1)
      assert.deepEqual(result.toolCalls[0], { id: 'call_abc', name: 'notes_save', arguments: '{"text":"buy milk"}' })
    },
  )
})

test('tool results are serialised in each provider format', async () => {
  const transcript = [
    { role: 'system', content: 'rules' },
    { role: 'user', content: 'save a note' },
    { role: 'assistant', content: '', toolCalls: [{ id: 'call_1', name: 'notes_save', arguments: '{"text":"hi"}' }] },
    { role: 'tool', content: '{"status":"ok"}', toolName: 'notes_save', toolCallId: 'call_1' },
  ]

  let ollamaBody = null
  await withFetch(
    async (_url, init) => {
      ollamaBody = JSON.parse(init.body)
      return ndjson({ message: { content: 'Saved.' }, done: true })
    },
    () =>
      chat({
        settings: { ...SETTINGS, providerMode: 'local' },
        vault: VAULT_EMPTY,
        messages: transcript,
        tools: TOOLS,
      }),
  )
  assert.deepEqual(ollamaBody.messages[2].tool_calls, [{ function: { name: 'notes_save', arguments: { text: 'hi' } } }])
  assert.deepEqual(ollamaBody.messages[3], { role: 'tool', content: '{"status":"ok"}', tool_name: 'notes_save' })

  let openRouterBody = null
  await withFetch(
    async (_url, init) => {
      openRouterBody = JSON.parse(init.body)
      return sse({ choices: [{ delta: { content: 'Saved.' } }] })
    },
    () =>
      chat({
        settings: { ...SETTINGS, providerMode: 'cloud' },
        vault: VAULT_WITH_KEY,
        messages: transcript,
        tools: TOOLS,
      }),
  )
  assert.equal(openRouterBody.messages[2].content, null)
  assert.deepEqual(openRouterBody.messages[2].tool_calls, [
    { id: 'call_1', type: 'function', function: { name: 'notes_save', arguments: '{"text":"hi"}' } },
  ])
  assert.deepEqual(openRouterBody.messages[3], { role: 'tool', tool_call_id: 'call_1', content: '{"status":"ok"}' })
})

test('tool messages are validated and capped', () => {
  const normalized = normalizeMessages([
    { role: 'user', content: 'hi' },
    { role: 'assistant', content: '', toolCalls: [{ id: 'c1', name: 'clock_now', arguments: {} }] },
    { role: 'tool', content: 'ok', toolName: 'clock_now', toolCallId: 'c1' },
  ])
  assert.equal(normalized[1].toolCalls[0].arguments, '{}')
  assert.equal(normalized[2].toolName, 'clock_now')
  assert.throws(() => normalizeMessages([{ role: 'tool', content: 'x' }]), /missing the tool/)
  assert.throws(() => normalizeMessages([{ role: 'assistant', content: '  ' }]), /empty/)
})

test('Qwen 3 models are detected and messages are validated', () => {
  assert.equal(isQwen3('qwen3:1.7b'), true)
  assert.equal(isQwen3('Qwen3.5'), true)
  assert.equal(isQwen3('llama3.1:8b'), false)
  assert.equal(isQwen3(''), false)

  assert.equal(normalizeMessages([{ role: 'user', content: 'ok' }]).length, 1)
  assert.throws(() => normalizeMessages([]), /nothing to send/)
  assert.throws(() => normalizeMessages([{ role: 'developer', content: 'x' }]), /role is not valid/)
  assert.throws(() => normalizeMessages([{ role: 'user', content: '   ' }]), /empty/)
  const tooMany = Array.from({ length: MAX_MESSAGES + 1 }, () => ({ role: 'user', content: 'x' }))
  assert.throws(() => normalizeMessages(tooMany), /too long/)
})

test('a model pull reports progress and resolves on success', async () => {
  const progress = []
  let body = null
  await withFetch(
    async (_url, init) => {
      body = JSON.parse(init.body)
      return ndjson(
        { status: 'pulling manifest' },
        { status: 'downloading', total: 100, completed: 40 },
        { status: 'downloading', total: 100, completed: 100 },
        { status: 'success' },
      )
    },
    async () => {
      const result = await pullOllamaModel({
        baseUrl: 'http://127.0.0.1:11434',
        model: 'qwen3:4b-q4_K_M',
        onProgress: (entry) => progress.push(entry),
      })
      assert.equal(result.status, 'success')
      assert.equal(body.model, 'qwen3:4b-q4_K_M')
      assert.equal(body.stream, true)
      assert.equal(progress.length, 4)
      assert.deepEqual(progress[1], { status: 'downloading', completed: 40, total: 100 })
    },
  )
})

test('a pull error line is reported and an unfinished pull is not success', async () => {
  await withFetch(
    async () => ndjson({ error: 'pull model manifest: file does not exist' }),
    async () => {
      await assert.rejects(
        () => pullOllamaModel({ baseUrl: 'http://127.0.0.1:11434', model: 'nope' }),
        /does not exist/,
      )
    },
  )

  await withFetch(
    async () => ndjson({ status: 'downloading', total: 10, completed: 3 }),
    async () => {
      await assert.rejects(
        () => pullOllamaModel({ baseUrl: 'http://127.0.0.1:11434', model: 'nope' }),
        /stopped before it finished/,
      )
    },
  )
})

test('a pull against an unreachable Ollama names the address', async () => {
  await withFetch(
    async () => {
      throw new TypeError('fetch failed')
    },
    async () => {
      await assert.rejects(
        () => pullOllamaModel({ baseUrl: 'http://127.0.0.1:11434', model: 'qwen3:4b-q4_K_M' }),
        /could not reach Ollama/,
      )
    },
  )
})
