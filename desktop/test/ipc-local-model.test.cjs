'use strict'

const assert = require('node:assert/strict')
const path = require('node:path')
const test = require('node:test')

const ELECTRON_DIR = path.join(__dirname, '..', 'electron')
const REFUSED = { ok: false, error: 'That install request was not accepted, so nothing was installed.' }
const ANSWER_TIMEOUT_MS = 1500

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

function stubInstalls(localModel) {
  const calls = []
  const original = localModel.installWizardLM
  localModel.installWizardLM = (options) => {
    const call = { ...options, aborted: false }
    calls.push(call)
    return new Promise((resolve, reject) => {
      call.settle = (value = { ok: true, model: localModel.WIZARDLM.tag, reply: 'ready' }) => resolve(value)
      options.signal?.addEventListener(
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
      localModel.installWizardLM = original
    },
  }
}

function createHarness() {
  const events = []
  const logs = []
  const settings = { ollamaBaseUrl: 'http://127.0.0.1:11434', ollamaModel: 'qwen3:4b-q4_K_M' }
  const context = {
    settings: {
      get: () => ({ ...settings }),
      update: (patch) => ({ settings: { ...settings, ...patch }, errors: [] }),
    },
    vault: { available: () => true, names: () => [], has: () => false, get: () => '', set: () => ({ saved: true }), remove: () => ({ removed: true }) },
    conversations: { list: () => [], get: () => ({ id: 'conv-1', title: 'Conversation', messages: [] }), create: () => ({ id: 'conv-1' }), append: () => ({ id: 'conv-1', title: 'Conversation' }) },
    tools: { list: () => [], get: () => ({}), run: async () => ({}) },
    speech: { running: false, start: () => ({ started: true }), stop: () => ({ stopped: true }), runProbe: async () => ({ ok: true, recognizers: [] }) },
    diagnostics: {
      info: (message, data) => logs.push({ level: 'info', message, data }),
      warn: (message, data) => logs.push({ level: 'warn', message, data }),
      error: (message, data) => logs.push({ level: 'error', message, data }),
    },
    app: { getVersion: () => '1.0.0' },
    userDataDir: 'C:\\\\Users\\\\test\\\\AppData\\\\Roaming\\\\Aura T1000',
    logDir: 'C:\\\\Users\\\\test\\\\AppData\\\\Roaming\\\\Aura T1000\\\\logs',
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

function answer(promise, channel) {
  let timer
  const limit = new Promise((_resolve, reject) => {
    timer = setTimeout(() => reject(new Error(`${channel} did not answer within ${ANSWER_TIMEOUT_MS} ms.`)), ANSWER_TIMEOUT_MS)
  })
  const guarded = Promise.race([promise, limit]).finally(() => clearTimeout(timer))
  guarded.catch(() => {})
  return guarded
}

test('the main process uses the renderer’s local-model install id and can stop it in order', async (t) => {
  const electron = stubElectron()
  t.after(() => electron.restore())

  const { registerIpc } = require(path.join(ELECTRON_DIR, 'ipc.cjs'))
  const localModel = require(path.join(ELECTRON_DIR, 'local-model.cjs'))
  const { context, event, events, logs } = createHarness()
  registerIpc(context, { getWindow: () => null })

  const call = (channel, payload) => {
    const handler = electron.handlers.get(channel)
    assert.equal(typeof handler, 'function', `${channel} must be registered`)
    return answer(handler(event, payload), channel)
  }
  const install = (payload) => call('providers:installLocalModel', payload)
  const cancel = (requestId) => answer(electron.handlers.get('providers:cancelLocalModelInstall')(null, requestId), 'providers:cancelLocalModelInstall')

  await t.test('runs the install under the id the renderer sent, and reports that id back', async (t) => {
    const installs = stubInstalls(localModel)
    t.after(installs.restore)
    events.length = 0

    const pending = install({ requestId: 'renderer-id-0001' })
    await Promise.resolve()

    assert.equal(installs.calls.length, 1, 'one request must start exactly one install')
    assert.equal(events[0].channel, 'setup:localModelProgress')
    assert.equal(events[0].payload.requestId, 'renderer-id-0001')
    assert.equal(events[0].payload.status, 'starting')

    installs.calls[0].settle({ ok: true, model: localModel.WIZARDLM.tag, reply: 'ready' })

    const result = await pending
    assert.equal(result.ok, true)
    assert.equal(result.requestId, 'renderer-id-0001')
    assert.equal(result.reply, 'ready')
  })

  await t.test('can be stopped before any progress event has been delivered', async (t) => {
    const installs = stubInstalls(localModel)
    t.after(installs.restore)
    events.length = 0

    const pending = install({ requestId: 'renderer-id-0002' })
    assert.deepEqual(await cancel('renderer-id-0002'), { stopped: true })
    assert.equal(installs.calls[0].aborted, true, 'stopping must abort the install that was started')

    const result = await pending
    assert.equal(result.ok, false)
    assert.equal(result.cancelled, true)
    assert.equal(result.requestId, 'renderer-id-0002')
    assert.deepEqual(await cancel('renderer-id-0002'), { stopped: false }, 'a finished install must not stay cancellable')
  })

  await t.test('refuses an unusable id instead of replacing it, and frees it afterwards', async (t) => {
    const installs = stubInstalls(localModel)
    t.after(installs.restore)
    events.length = 0

    for (const requestId of ['', 'short', 'has space', undefined, 'x'.repeat(65)]) {
      assert.deepEqual(await install({ requestId }), REFUSED, `an id of ${JSON.stringify(requestId)} must be refused`)
    }
    assert.equal(installs.calls.length, 0, 'a refused request must not start an install')
    assert.deepEqual(events, [], 'a refused request must not report progress')

    const pending = install({ requestId: '12345678' })
    assert.deepEqual(await install({ requestId: '12345678' }), REFUSED)
    assert.equal(installs.calls.length, 1, 'the running install must not be restarted')
    assert.deepEqual(await cancel('12345678'), { stopped: true })
    assert.equal((await pending).cancelled, true)

    const next = install({ requestId: '12345678' })
    await Promise.resolve()
    assert.equal(installs.calls.length, 2)
    installs.calls[1].settle()
    assert.equal((await next).ok, true)
  })
})
