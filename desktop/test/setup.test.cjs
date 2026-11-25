'use strict'

const assert = require('node:assert/strict')
const test = require('node:test')
const { collectSetup } = require('../electron/setup.cjs')
const { sanitize } = require('../electron/settings.cjs')

const SETTINGS = {
  ollamaBaseUrl: 'http://127.0.0.1:11434',
  ollamaModel: 'qwen3:4b-q4_K_M',
  cloudProvider: 'openrouter',
  cloudModel: 'openrouter/auto',
  ollamaCloudModel: '',
  voiceOutput: 'system',
  systemVoiceName: '',
  wakeCulture: 'en-US',
}

const REACHABLE = (models) => async () => ({ reachable: true, latencyMs: 12, models, error: '' })
const UNREACHABLE = async () => ({
  reachable: false,
  latencyMs: 3,
  models: [],
  error: 'Aura could not reach Ollama at http://127.0.0.1:11434.',
})

function vaultWith(names = []) {
  return {
    has: (name) => names.includes(name),
    get: (name) => (names.includes(name) ? 'secret-value' : ''),
  }
}

test('a pulled model makes the local route ready', async () => {
  const setup = await collectSetup({
    settings: SETTINGS,
    vault: vaultWith(),
    probeOllama: REACHABLE(['qwen3:4b-q4_K_M', 'llama3.1:8b']),
  })
  assert.equal(setup.ollama.reachable, true)
  assert.equal(setup.ollama.modelReady, true)
  assert.equal(setup.ready, true)
  assert.equal(setup.ollama.models.length, 2)
  assert.equal(setup.ollama.latencyMs, 12)
  assert.equal(setup.cloud.configured, false)
  assert.match(setup.cloud.detail, /OpenRouter API key/)
})

test('a running Ollama without the configured model is not ready', async () => {
  const setup = await collectSetup({
    settings: SETTINGS,
    vault: vaultWith(),
    probeOllama: REACHABLE(['llama3.1:8b']),
  })
  assert.equal(setup.ollama.reachable, true)
  assert.equal(setup.ollama.modelReady, false)
  assert.equal(setup.ready, false)
  assert.equal(setup.ollama.error, '')
})

test('an unreachable Ollama keeps its error and the cloud can still make the route ready', async () => {
  const setup = await collectSetup({
    settings: SETTINGS,
    vault: vaultWith(['openrouter.apiKey']),
    probeOllama: UNREACHABLE,
  })
  assert.equal(setup.ollama.reachable, false)
  assert.equal(setup.ollama.modelReady, false)
  assert.match(setup.ollama.error, /could not reach Ollama/)
  assert.equal(setup.cloud.configured, true)
  assert.equal(setup.ready, true)
})

test('Ollama Cloud needs a model as well as a key', async () => {
  const setup = await collectSetup({
    settings: { ...SETTINGS, cloudProvider: 'ollama-cloud' },
    vault: vaultWith(['ollamaCloud.apiKey']),
    probeOllama: UNREACHABLE,
  })
  assert.equal(setup.cloud.provider, 'ollama-cloud')
  assert.equal(setup.cloud.configured, false)
  assert.match(setup.cloud.detail, /Ollama Cloud model/)
  assert.equal(setup.ready, false)
})

test('the voice summary reports configuration without exposing a key value', async () => {
  const setup = await collectSetup({
    settings: { ...SETTINGS, voiceOutput: 'elevenlabs' },
    vault: vaultWith(['elevenlabs.apiKey']),
    probeOllama: REACHABLE([SETTINGS.ollamaModel]),
  })
  assert.equal(setup.voice.output, 'elevenlabs')
  assert.equal(setup.voice.elevenLabsConfigured, true)
  assert.equal(setup.voice.culture, 'en-US')
  assert.equal(JSON.stringify(setup).includes('secret-value'), false)
})

test('the first-run flag defaults to shown and only accepts booleans', () => {
  assert.equal(sanitize({}).settings.setupDismissed, false)
  assert.equal(sanitize({ setupDismissed: true }).settings.setupDismissed, true)
  const rejected = sanitize({ setupDismissed: 'yes' })
  assert.equal(rejected.settings.setupDismissed, false)
  assert.match(rejected.errors[0], /setupDismissed must be true or false/)
})
