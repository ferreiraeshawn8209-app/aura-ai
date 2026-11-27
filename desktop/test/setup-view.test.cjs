'use strict'

/**
 * The Setup screen's pull lifecycle, driven through the real view.
 *
 * The view is loaded in jsdom with a stub bridge, so no Electron and no Ollama are involved. The
 * regression this covers: the pull id used to arrive only with the first progress event, so leaving
 * the screen before that event left the download running.
 */

const assert = require('node:assert/strict')
const fs = require('node:fs')
const os = require('node:os')
const path = require('node:path')
const test = require('node:test')
const { pathToFileURL } = require('node:url')
const { JSDOM } = require('jsdom')

const RENDERER = path.join(__dirname, '..', 'src', 'renderer')

const nodeSetTimeout = setTimeout
const wait = (ms) => new Promise((resolve) => nodeSetTimeout(resolve, ms))

async function waitFor(predicate, what, timeoutMs = 3000) {
  const deadline = Date.now() + timeoutMs
  while (Date.now() < deadline) {
    const value = predicate()
    if (value) return value
    await wait(10)
  }
  throw new Error(`Timed out waiting for ${what}.`)
}

/** `desktop/` is a CommonJS package, so the ES-module renderer is staged with its own type marker. */
function stageRenderer() {
  const root = fs.mkdtempSync(path.join(os.tmpdir(), 'aura-setup-'))
  fs.cpSync(RENDERER, root, { recursive: true })
  fs.writeFileSync(path.join(root, 'package.json'), '{"type":"module"}\n', 'utf8')
  return root
}

const STATUS = {
  ollama: {
    address: 'http://127.0.0.1:11434',
    model: 'qwen3:4b-q4_K_M',
    modelReady: false,
    reachable: true,
    latencyMs: 12,
    models: ['qwen3:1.7b'],
    error: '',
  },
  cloud: { provider: 'openrouter', model: 'openrouter/auto', configured: false, detail: 'No OpenRouter API key is saved.' },
  voice: { output: 'system', elevenLabsConfigured: false, culture: 'en-US' },
  ready: false,
}

test('leaving the Setup screen stops a pull that has sent no progress event yet', async (t) => {
  const root = stageRenderer()
  const dom = new JSDOM('<div id="workspace"></div>', { url: 'https://aura.test/app/' })
  const doc = dom.window.document
  const pulls = []
  const cancels = []

  dom.window.aura = {
    setup: { status: async () => STATUS },
    providers: {
      // A download that stays in flight for the whole test.
      pullModel: (model, requestId) => {
        pulls.push({ model, requestId })
        return new Promise(() => {})
      },
      cancelPull: (requestId) => {
        cancels.push(requestId)
        return Promise.resolve({ stopped: true })
      },
      onPullProgress: () => () => {},
      installLocalModel: () => new Promise(() => {}),
      cancelLocalModelInstall: (requestId) => {
        cancels.push(requestId)
        return Promise.resolve({ stopped: true })
      },
      onLocalModelProgress: () => () => {},
    },
    app: { openExternal: async () => ({ opened: true }) },
    voice: { probe: async () => ({ ok: true, recognizers: [] }) },
  }

  const previous = { window: globalThis.window, document: globalThis.document, setInterval: globalThis.setInterval }
  globalThis.window = dom.window
  globalThis.document = doc
  globalThis.setInterval = () => 0
  t.after(() => {
    dom.window.close()
    Object.assign(globalThis, previous)
    fs.rmSync(root, { recursive: true, force: true })
  })

  const { renderSetup } = await import(pathToFileURL(path.join(root, 'views', 'setup.js')).href)
  const container = doc.querySelector('#workspace')
  const ctx = { navigate: () => {}, speak: async () => {}, saveSettings: async () => ({ settings: {} }) }
  const pullButton = () =>
    waitFor(
      () => {
        const button = container.querySelector('#setup-pull')
        return button && !button.hidden ? button : null
      },
      'the Pull model button',
    )

  // Leaving without a pull must not cancel anything.
  const idleCleanup = renderSetup(container, ctx)
  await pullButton()
  idleCleanup()
  assert.deepEqual(cancels, [], 'leaving with no pull in flight must not stop anything')

  // A pull is in flight and no progress event has been delivered; leaving must still stop it.
  const cleanup = renderSetup(container, ctx)
  const button = await pullButton()
  button.click()
  await waitFor(() => pulls.length === 1, 'the pull to start')
  assert.equal(pulls[0].model, STATUS.ollama.model)
  assert.ok(pulls[0].requestId, 'the screen must know the pull id before any progress event')
  assert.deepEqual(cancels, [])

  cleanup()
  assert.deepEqual(cancels, [pulls[0].requestId], 'leaving must stop the pull it started')
})

test('clicking Install WizardLM starts an install, progress updates the line, and leaving cancels it', async (t) => {
  const root = stageRenderer()
  const dom = new JSDOM('<div id="workspace"></div>', { url: 'https://aura.test/app/' })
  const doc = dom.window.document
  const installs = []
  const cancels = []
  let progressHandler = null

  dom.window.aura = {
    setup: { status: async () => STATUS },
    providers: {
      pullModel: () => new Promise(() => {}),
      cancelPull: (requestId) => {
        cancels.push(requestId)
        return Promise.resolve({ stopped: true })
      },
      onPullProgress: () => () => {},
      installLocalModel: (requestId) => {
        installs.push(requestId)
        return new Promise(() => {})
      },
      cancelLocalModelInstall: (requestId) => {
        cancels.push(requestId)
        return Promise.resolve({ stopped: true })
      },
      onLocalModelProgress: (handler) => {
        progressHandler = handler
        return () => {}
      },
    },
    app: { openExternal: async () => ({ opened: true }) },
    voice: { probe: async () => ({ ok: true, recognizers: [] }) },
  }

  const previous = { window: globalThis.window, document: globalThis.document, setInterval: globalThis.setInterval }
  globalThis.window = dom.window
  globalThis.document = doc
  globalThis.setInterval = () => 0
  t.after(() => {
    dom.window.close()
    Object.assign(globalThis, previous)
    fs.rmSync(root, { recursive: true, force: true })
  })

  const { renderSetup } = await import(pathToFileURL(path.join(root, 'views', 'setup.js')).href)
  const container = doc.querySelector('#workspace')
  const ctx = { navigate: () => {}, speak: async () => {}, saveSettings: async () => ({ settings: {} }) }
  const installButton = () =>
    waitFor(
      () => {
        const button = container.querySelector('#setup-install-local')
        return button && !button.hidden ? button : null
      },
      'the Install WizardLM button',
    )
  const textNode = () => container.querySelector('#setup-local-install-text')

  // Leaving without an install in flight must not cancel anything.
  const idleCleanup = renderSetup(container, ctx)
  await installButton()
  idleCleanup()
  assert.deepEqual(cancels, [], 'leaving with no install in flight must not stop anything')

  // Clicking starts an install and records its request id before any progress event.
  const cleanup = renderSetup(container, ctx)
  const button = await installButton()
  button.click()
  await waitFor(() => installs.length === 1, 'the install to start')
  const requestId = installs[0]
  assert.ok(requestId, 'the screen must know the install id before any progress event')
  assert.deepEqual(cancels, [])

  // A matching progress event updates the status line.
  await waitFor(() => textNode() && !textNode().hidden, 'the install status line')
  progressHandler({ requestId, status: 'downloading', completed: 5, total: 10 })
  await waitFor(() => textNode().textContent.includes('downloading'), 'the progress update')
  assert.equal(textNode().textContent, 'downloading · 50%')

  // Leaving cancels the install it started.
  cleanup()
  assert.deepEqual(cancels, [requestId], 'leaving must stop the install it started')
})
