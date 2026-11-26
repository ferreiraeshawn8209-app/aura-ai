'use strict'

/**
 * The main process's pull id handling and cancel ordering, exercised without Electron.
 *
 * `ipc.cjs` is loaded against a stubbed `electron` module, so the handlers it registers can be called
 * directly, and `providers.pullOllamaModel` is replaced by a stub that behaves like a real download:
 * it stays pending until the test settles it, and rejects with an `AbortError` when its signal aborts.
 *
 * The behaviour these cover is the contract the Setup screen depends on:
 *   1. the pull runs under the id the renderer chose, and progress events carry that same id;
 *   2. stopping works the instant the pull has been requested, before any progress event, because the
 *      controller is registered synchronously rather than after an await;
 *   3. an id the main process cannot use — missing, malformed, or already running — is refused rather
 *      than silently replaced, and becomes usable again once that pull has finished.
 *
 * Every handler call goes through `answer`, so a regression that leaves a handler waiting fails the
 * test with a message instead of stalling the suite.
 */

const assert = require('node:assert/strict')
const path = require('node:path')
const test = require('node:test')

const ELECTRON_DIR = path.join(__dirname, '..', 'electron')
const REFUSED = { ok: false, error: 'That pull request was not accepted, so nothing was downloaded.' }
const MODEL = 'qwen3:4b-q4_K_M'
const ANSWER_TIMEOUT_MS = 1500

/** Replaces `require('electron')` so `ipc.cjs` loads outside a running app. */
function stubElectron() {
  const resolved = require.resolve('electron')
  const previous = require.cache[resolved]
  const handlers = new Map()
  require.cache[resolved] = {
    id: resolved,
    filename: resolved,
    loaded: true,
    exports: {
      shell: { openPath: async () => '', openExternal: async () => {}, showItemInFolder: () => {} },
      ipcMain: {
        handle: (channel, handler) => handlers.set(channel, handler),
        removeHandler: (channel) => handlers.delete(channel),
      },
    },
  }
  return {
    handlers,
    restore() {
      if (previous) require.cache[resolved] = previous
      else delete require.cache[resolved]
    },
  }
}

/** Stands in for `providers.pullOllamaModel`; nothing is downloaded and no socket is opened. */
function stubPulls(providers) {
  const calls = []
  const original = providers.pullOllamaModel
  providers.pullOllamaModel = ({ signal, ...options }) => {
    const call = { ...options, signal, aborted: false }
    calls.push(call)
    return new Promise((resolve, reject) => {
      call.settle = (value = { status: 'success' }) => resolve(value)
      signal?.addEventListener(
        'abort',
        () => {
          call.aborted = true
          reject(Object.assign(new Error('The operation was aborted.'), { name: 'AbortError' }))
        },
        { once: true },
      )
    })
  }
  return {
    calls,
    restore() {
      providers.pullOllamaModel = original
    },
  }
}

/** The smallest context `registerIpc` needs, plus a sender that records what reached the renderer. */
function createHarness() {
  const events = []
  const logs = []
  const settings = { ollamaBaseUrl: 'http://127.0.0.1:11434', ollamaModel: MODEL }
  const context = {
    settings: {
      get: () => ({ ...settings }),
      update: (patch) => ({ settings: { ...settings, ...patch }, errors: [] }),
    },
    vault: {
      available: () => true,
      names: () => [],
      has: () => false,
      get: () => '',
      set: () => ({ saved: true }),
      remove: () => ({ removed: true }),
    },
    conversations: {
      list: () => [],
      get: () => ({ id: 'conv-1', title: 'Conversation', messages: [] }),
      create: () => ({ id: 'conv-1' }),
      append: () => ({ id: 'conv-1', title: 'Conversation' }),
    },
    tools: { list: () => [], get: () => ({}), run: async () => ({}) },
    speech: {
      running: false,
      start: () => ({ started: true }),
      stop: () => ({ stopped: true }),
      runProbe: async () => ({ ok: true, recognizers: [] }),
    },
    diagnostics: {
      info: (message, data) => logs.push({ level: 'info', message, data }),
      warn: (message, data) => logs.push({ level: 'warn', message, data }),
      error: (message, data) => logs.push({ level: 'error', message, data }),
    },
    app: { getVersion: () => '1.0.0' },
    userDataDir: 'C:\\Users\\test\\AppData\\Roaming\\Aura T1000',
    logDir: 'C:\\Users\\test\\AppData\\Roaming\\Aura T1000\\logs',
    wakePhrase: 'yo, yo, yo',
  }
  const event = {
    sender: {
      isDestroyed: () => false,
      send: (channel, payload) => events.push({ channel, payload }),
    },
  }
  return { context, event, events, logs }
}

/**
 * Awaits a handler's answer, but gives up after [ANSWER_TIMEOUT_MS] so a broken handler cannot leave
 * the test runner waiting on a promise that will never settle.
 */
function answer(promise, channel) {
  let timer
  const limit = new Promise((_resolve, reject) => {
    timer = setTimeout(
      () => reject(new Error(`${channel} did not answer within ${ANSWER_TIMEOUT_MS} ms.`)),
      ANSWER_TIMEOUT_MS,
    )
  })
  const guarded = Promise.race([promise, limit]).finally(() => clearTimeout(timer))
  // A failed assertion can abandon this promise before it settles; keep that from surfacing as an
  // unhandled rejection attributed to whichever test is running by then.
  guarded.catch(() => {})
  return guarded
}

test('the main process uses the renderer’s pull id and can stop a pull in order', async (t) => {
  const electron = stubElectron()
  t.after(() => electron.restore())

  const { registerIpc } = require(path.join(ELECTRON_DIR, 'ipc.cjs'))
  const providers = require(path.join(ELECTRON_DIR, 'providers.cjs'))
  const { context, event, events, logs } = createHarness()
  registerIpc(context, { getWindow: () => null })

  /** Calls a registered handler by channel, with the answer guard applied. */
  const call = (channel, payload) => {
    const handler = electron.handlers.get(channel)
    assert.equal(typeof handler, 'function', `${channel} must be registered`)
    return answer(handler(event, payload), channel)
  }
  const pull = (payload) => call('providers:pullModel', payload)
  const cancel = (requestId) => answer(electron.handlers.get('providers:cancelPull')(null, requestId), 'providers:cancelPull')

  await t.test('runs the pull under the id the renderer sent, and reports that id back', async (t) => {
    const pulls = stubPulls(providers)
    t.after(pulls.restore)
    events.length = 0

    const pending = pull({ model: MODEL, requestId: 'renderer-id-0001' })
    await Promise.resolve()

    assert.equal(pulls.calls.length, 1, 'one request must start exactly one download')
    assert.equal(pulls.calls[0].model, MODEL)
    assert.equal(pulls.calls[0].baseUrl, 'http://127.0.0.1:11434')
    assert.deepEqual(
      events,
      [
        {
          channel: 'setup:pullProgress',
          payload: { requestId: 'renderer-id-0001', model: MODEL, status: 'starting', completed: 0, total: 0 },
        },
      ],
      'the first progress event must carry the renderer’s own id, not a generated one',
    )

    pulls.calls[0].settle({ status: 'success', completed: 10, total: 10 })

    assert.deepEqual(await pending, {
      ok: true,
      requestId: 'renderer-id-0001',
      status: 'success',
      completed: 10,
      total: 10,
    })
    assert.equal(events.length, 1, 'the handler must not invent progress of its own')
    assert.deepEqual(logs.at(-1), {
      level: 'info',
      message: 'An Ollama model pull finished.',
      data: { model: MODEL },
    })
  })

  await t.test('can be stopped before any progress event has been delivered', async (t) => {
    const pulls = stubPulls(providers)
    t.after(pulls.restore)
    events.length = 0

    const pending = pull({ model: MODEL, requestId: 'renderer-id-0002' })
    // Nothing has been awaited since the request: a cancel sent now must still find the controller,
    // which is why it is registered before the handler's first await.
    assert.deepEqual(await cancel('renderer-id-0002'), { stopped: true })
    assert.equal(pulls.calls[0].aborted, true, 'stopping must abort the download that was started')

    assert.deepEqual(await pending, {
      ok: false,
      cancelled: true,
      requestId: 'renderer-id-0002',
      error: 'Stopped.',
    })
    assert.deepEqual(logs.at(-1), {
      level: 'info',
      message: 'An Ollama model pull was stopped.',
      data: { model: MODEL },
    })
    assert.deepEqual(
      await cancel('renderer-id-0002'),
      { stopped: false },
      'a pull that has finished must not stay cancellable',
    )
  })

  await t.test('refuses an unusable id instead of replacing it, and frees it afterwards', async (t) => {
    const pulls = stubPulls(providers)
    t.after(pulls.restore)
    events.length = 0

    for (const requestId of ['', 'short', 'has space', undefined, 'x'.repeat(65)]) {
      assert.deepEqual(
        await pull({ model: MODEL, requestId }),
        REFUSED,
        `an id of ${JSON.stringify(requestId)} must be refused`,
      )
    }
    assert.equal(pulls.calls.length, 0, 'a refused request must not start a download')
    assert.deepEqual(events, [], 'a refused request must not report progress')

    // Eight characters is the shortest accepted id, and a running id must not be taken over.
    const pending = pull({ model: MODEL, requestId: '12345678' })
    assert.deepEqual(await pull({ model: MODEL, requestId: '12345678' }), REFUSED)
    assert.equal(pulls.calls.length, 1, 'the running download must not be restarted')
    assert.deepEqual(await cancel('12345678'), { stopped: true }, 'the pull that owns the id must be the one stopped')
    assert.equal((await pending).cancelled, true)

    // The id is released when its pull ends, so it can be used again.
    const next = pull({ model: MODEL, requestId: '12345678' })
    await Promise.resolve()
    assert.equal(pulls.calls.length, 2)
    pulls.calls[1].settle()
    assert.deepEqual(await next, { ok: true, requestId: '12345678', status: 'success' })
  })
})
