'use strict'

/**
 * Drives the real Conversation screen through a scripted chat turn.
 *
 * The renderer is loaded as shipped — `app.js`, `api.js` and `views/chat.js` — inside jsdom, with
 * `window.aura` replaced by a stub whose `chat.send` replays a fixed event script. No provider, no
 * network and no Electron are involved, so this runs with `npm test`.
 *
 * The six-screen smoke probe only proves each screen draws; these tests cover how the conversation
 * behaves while and after a reply arrives:
 *   1. streamed text stays raw while the reply is arriving and becomes markdown when it ends;
 *   2. stopping a reply produces exactly one "Stopped." message, not one per layer;
 *   3. the status bar says when a cloud provider answered because local failed, and does not when
 *      the local model answered.
 *
 * The renderer lives in a CommonJS package, so the staged copy carries `{"type":"module"}` to let
 * Node load it as ES modules.
 */

const assert = require('node:assert/strict')
const fs = require('node:fs')
const os = require('node:os')
const path = require('node:path')
const test = require('node:test')
const { pathToFileURL } = require('node:url')
const { JSDOM } = require('jsdom')

const RENDERER = path.join(__dirname, '..', 'src', 'renderer')

const SETTINGS = {
  setupDismissed: true,
  providerMode: 'auto',
  ollamaBaseUrl: 'http://127.0.0.1:11434',
  ollamaModel: 'qwen3:4b-q4_K_M',
  cloudProvider: 'openrouter',
  cloudModel: 'openai/gpt-4o-mini',
  voiceOutput: 'windows',
  autoSpeak: false,
  handsFreeOnStart: false,
  wakeCulture: 'en-US',
  acknowledgement: "I'll be back",
  systemVoiceName: '',
  speechRate: 1,
  speechPitch: 1,
  closeToTray: true,
  launchAtLogin: false,
}

const wait = (ms) => new Promise((resolve) => setTimeout(resolve, ms))

async function waitFor(predicate, what, timeoutMs = 3000) {
  const deadline = Date.now() + timeoutMs
  while (Date.now() < deadline) {
    const value = predicate()
    if (value) return value
    await wait(10)
  }
  throw new Error(`Timed out waiting for ${what}.`)
}

function stageRenderer() {
  const root = fs.mkdtempSync(path.join(os.tmpdir(), 'aura-renderer-'))
  fs.cpSync(RENDERER, root, { recursive: true })
  fs.writeFileSync(path.join(root, 'package.json'), '{"type":"module"}\n', 'utf8')
  return root
}

/** Boots the renderer against a stub bridge and returns the handles a test needs to drive a turn. */
async function openApp() {
  const root = stageRenderer()
  const html = fs.readFileSync(path.join(root, 'index.html'), 'utf8')
  const dom = new JSDOM(html, { url: 'https://aura.test/app/' })
  const doc = dom.window.document
  const chatHandlers = new Set()
  const turns = []
  const sends = []
  const stops = []
  const control = { pendingStop: null }

  const emit = (event) => {
    for (const handler of [...chatHandlers]) handler(event)
  }

  const bridge = {
    app: {
      info: async () => ({
        version: '1.0.0',
        name: 'Aura T1000',
        wakePhrase: 'yo, yo, yo',
        dataDir: 'C:\\Users\\test\\AppData\\Roaming\\Aura T1000',
        settingsPath: 'C:\\Users\\test\\AppData\\Roaming\\Aura T1000\\settings.json',
        logPath: 'C:\\Users\\test\\AppData\\Roaming\\Aura T1000\\logs\\aura-desktop.log',
        secretsAvailable: true,
        system: {
          platform: 'win32',
          arch: 'x64',
          osRelease: '10.0.22631',
          cpuModel: 'Test CPU',
          cpuCount: 8,
          freeMemoryGb: 12,
          uptimeHours: 1,
          electronVersion: '45.5.0',
        },
        conversationCount: 0,
      }),
      openDataFolder: async () => '',
      openLogs: async () => '',
      openExternal: async () => ({ opened: true }),
    },
    settings: {
      get: async () => ({ ...SETTINGS }),
      update: async (patch) => ({ settings: { ...SETTINGS, ...patch }, errors: [] }),
      onChanged: () => () => {},
    },
    secrets: {
      status: async () => ({ available: true, names: [], configured: {} }),
      set: async () => ({ saved: true }),
      clear: async () => ({ removed: true }),
    },
    providers: {
      localModels: async () => ({ models: [] }),
      cloudModels: async () => ({ models: [] }),
      elevenLabsVoices: async () => ({ voices: [] }),
      pullModel: async () => ({ ok: true }),
      cancelPull: async () => ({ stopped: true }),
      onPullProgress: () => () => {},
    },
    setup: { status: async () => ({ ok: true, checks: [] }) },
    chat: {
      send: (payload) => {
        sends.push(payload)
        const next = turns.shift()
        if (!next) return Promise.resolve({ ok: false, error: 'The test scripted no turn.' })
        return next({ payload, emit })
      },
      stop: async (requestId) => {
        stops.push(requestId)
        control.pendingStop?.()
        return { stopped: true }
      },
      approveTool: async () => ({ accepted: true }),
      onEvent: (handler) => {
        chatHandlers.add(handler)
        return () => chatHandlers.delete(handler)
      },
    },
    conversations: {
      list: async () => [],
      get: async (id) => ({ id, title: 'Conversation', messages: [] }),
      rename: async () => ({ renamed: true }),
      remove: async () => ({ removed: true }),
      search: async () => [],
    },
    voice: {
      probe: async () => ({ ok: true, recognizers: [] }),
      start: async () => ({ started: false }),
      stop: async () => ({ stopped: true }),
      onEvent: () => () => {},
    },
    tts: { speak: async () => ({ kind: 'off' }) },
    tools: { list: async () => [], run: async () => ({ ok: true }) },
    diagnostics: {
      info: async () => ({ providers: { local: { ok: true, models: [], latencyMs: 1 }, cloud: { ok: false } } }),
      logs: async () => ({ recent: [], file: [] }),
      export: async () => ({ path: '' }),
    },
    events: { onTrayAction: () => () => {} },
  }

  dom.window.aura = bridge
  const previous = {
    window: globalThis.window,
    document: globalThis.document,
    setInterval: globalThis.setInterval,
  }
  // app.js starts a 15-second status refresh interval during boot. This renderer-only test does
  // not need a live clock, and the Node global timer would otherwise keep the test worker alive.
  globalThis.setInterval = () => 0
  globalThis.window = dom.window
  globalThis.document = doc

  await import(pathToFileURL(path.join(root, 'app.js')).href)
  await waitFor(() => doc.querySelector('#workspace')?.dataset.view === 'dashboard', 'the app to boot')
  doc.querySelector('[data-nav="chat"]').click()
  await waitFor(() => doc.querySelector('#chat-input'), 'the conversation screen')

  return {
    doc,
    sends,
    stops,
    /** Queues the scripted provider stream for the next `chat.send`. */
    queueTurn: (script) => turns.push(script),
    /** Lets the scripted turn hand the stop handler to the stub `chat.stop`. */
    deferStop: (fn) => {
      control.pendingStop = fn
    },
    /** Types a message, presses Send, and resolves once the reply has finished drawing. */
    async send(text) {
      const before = doc.querySelectorAll('.message--assistant').length
      doc.querySelector('#chat-input').value = text
      doc.querySelector('#chat-send').click()
      await waitFor(
        () =>
          doc.querySelectorAll('.message--assistant').length > before &&
          !doc.querySelector('[data-streaming="true"]'),
        `the reply to "${text}"`,
      )
    },
    close() {
      globalThis.setInterval = previous.setInterval
      globalThis.window = previous.window
      globalThis.document = previous.document
      dom.window.close()
      fs.rmSync(root, { recursive: true, force: true })
    },
  }
}

test('a scripted chat turn behaves as the Conversation screen promises', async (t) => {
  const app = await openApp()
  const { doc } = app
  t.after(() => app.close())

  await t.test('shows the streamed text raw and formats it as markdown when the turn ends', async () => {
    let whileStreaming = null
    app.queueTurn(async ({ emit }) => {
      emit({ type: 'start', requestId: 'req-md', conversationId: 'conv-1' })
      emit({ type: 'delta', text: '**Bold** ' })
      emit({ type: 'delta', text: 'and `code`' })
      const node = doc.querySelector('[data-streaming="true"] [data-stream-text]')
      whileStreaming = {
        text: node.textContent,
        strong: node.querySelectorAll('strong').length,
        code: node.querySelectorAll('code').length,
      }
      emit({ type: 'route', provider: 'ollama', model: 'qwen3:4b-q4_K_M', reason: 'local Ollama' })
      emit({
        type: 'done',
        requestId: 'req-md',
        conversationId: 'conv-1',
        provider: 'ollama',
        model: 'qwen3:4b-q4_K_M',
        latencyMs: 1200,
        title: 'Markdown turn',
        text: '**Bold** and `code`',
      })
      return {
        ok: true,
        requestId: 'req-md',
        conversationId: 'conv-1',
        title: 'Markdown turn',
        text: '**Bold** and `code`',
        provider: 'ollama',
        model: 'qwen3:4b-q4_K_M',
        latencyMs: 1200,
        fellBack: false,
      }
    })

    await app.send('Show me formatting')

    assert.deepEqual(
      whileStreaming,
      { text: '**Bold** and `code`', strong: 0, code: 0 },
      'a streaming reply must stay plain text until the turn ends',
    )

    const replies = doc.querySelectorAll('.message--assistant')
    const reply = replies[replies.length - 1]
    assert.equal(reply.hasAttribute('data-streaming'), false, 'the finished reply must leave the streaming state')
    assert.equal(reply.querySelector('.message__text strong')?.textContent, 'Bold')
    assert.equal(reply.querySelector('.message__text code')?.textContent, 'code')
    assert.equal(reply.querySelector('.message__text').textContent, 'Bold and code')
    assert.match(reply.querySelector('.message__meta').textContent, /Local Ollama/)
  })

  await t.test('shows "Stopped." exactly once when a reply is cancelled', async () => {
    app.queueTurn(
      async ({ emit }) =>
        new Promise((resolve) => {
          emit({ type: 'start', requestId: 'req-stop', conversationId: 'conv-1' })
          emit({ type: 'delta', text: 'Half an ans' })
          app.deferStop(() => {
            emit({ type: 'cancelled', requestId: 'req-stop', conversationId: 'conv-1', message: 'Stopped.' })
            resolve({ ok: false, cancelled: true, requestId: 'req-stop', conversationId: 'conv-1', error: 'Stopped.' })
          })
        }),
    )

    doc.querySelector('#chat-input').value = 'A long answer please'
    doc.querySelector('#chat-send').click()
    await waitFor(() => doc.querySelector('[data-streaming="true"]'), 'the reply to start')
    doc.querySelector('#chat-stop').click()
    await waitFor(() => !doc.querySelector('[data-streaming="true"]'), 'the cancelled reply to close')
    await wait(20)

    assert.deepEqual(app.stops, ['req-stop'], 'the Stop button must stop the turn it was shown for')
    const text = doc.querySelector('#workspace').textContent
    const stopped = text.match(/Stopped\./g) ?? []
    assert.equal(stopped.length, 1, `"Stopped." appeared ${stopped.length} times in: ${text}`)
    assert.equal(
      doc.querySelectorAll('#workspace .notice--warn').length,
      0,
      'a cancelled reply must not also add a warning notice',
    )
    assert.equal(doc.querySelector('#chat-status').textContent, 'Ready')
    assert.equal(doc.querySelector('#chat-send').hidden, false)
    assert.equal(doc.querySelector('#chat-stop').hidden, true)
  })

  await t.test('flags a cloud fallback in the status bar, and not a local answer', async () => {
    app.queueTurn(async ({ emit }) => {
      emit({ type: 'start', requestId: 'req-cloud', conversationId: 'conv-2' })
      emit({ type: 'delta', text: 'Cloud answer' })
      emit({ type: 'route', provider: 'openrouter', model: 'openai/gpt-4o-mini', reason: 'cloud fallback' })
      emit({
        type: 'done',
        requestId: 'req-cloud',
        conversationId: 'conv-2',
        provider: 'openrouter',
        model: 'openai/gpt-4o-mini',
        latencyMs: 800,
        fellBack: true,
        title: 'Cloud turn',
        text: 'Cloud answer',
      })
      return {
        ok: true,
        requestId: 'req-cloud',
        conversationId: 'conv-2',
        title: 'Cloud turn',
        text: 'Cloud answer',
        provider: 'openrouter',
        model: 'openai/gpt-4o-mini',
        latencyMs: 800,
        fellBack: true,
      }
    })

    await app.send('Answer from anywhere')
    await waitFor(
      () => doc.querySelector('#status-route').textContent === 'Route: OpenRouter (fallback)',
      'the fallback chip',
    )
    assert.equal(doc.querySelector('#status-model').textContent, 'Model: openai/gpt-4o-mini')

    app.queueTurn(async ({ emit }) => {
      emit({ type: 'start', requestId: 'req-local', conversationId: 'conv-2' })
      emit({ type: 'delta', text: 'Local answer' })
      emit({ type: 'route', provider: 'ollama', model: 'qwen3:4b-q4_K_M', reason: 'local Ollama' })
      emit({
        type: 'done',
        requestId: 'req-local',
        conversationId: 'conv-2',
        provider: 'ollama',
        model: 'qwen3:4b-q4_K_M',
        latencyMs: 600,
        fellBack: false,
        title: 'Local turn',
        text: 'Local answer',
      })
      return {
        ok: true,
        requestId: 'req-local',
        conversationId: 'conv-2',
        title: 'Local turn',
        text: 'Local answer',
        provider: 'ollama',
        model: 'qwen3:4b-q4_K_M',
        latencyMs: 600,
        fellBack: false,
      }
    })

    await app.send('Answer locally')
    await waitFor(() => doc.querySelector('#status-route').textContent === 'Route: Local Ollama', 'the local route')
    assert.doesNotMatch(doc.querySelector('#status-route').textContent, /fallback/)
  })
})
