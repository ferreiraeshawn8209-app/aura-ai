'use strict'

const assert = require('node:assert/strict')
const fs = require('node:fs')
const os = require('node:os')
const path = require('node:path')
const test = require('node:test')
const {
  DEFAULTS,
  WAKE_PHRASE,
  DEFAULT_ACKNOWLEDGEMENT,
  sanitize,
  normalizeBaseUrl,
  SettingsStore,
} = require('../electron/settings.cjs')

test('the established wake phrase and acknowledgement are the defaults', () => {
  assert.equal(WAKE_PHRASE, 'yo, yo, yo')
  assert.equal(DEFAULT_ACKNOWLEDGEMENT, "I'll be back")
  assert.equal(DEFAULTS.acknowledgement, "I'll be back")
  assert.equal(DEFAULTS.providerMode, 'auto')
})

test('automatic routing is the default and local Ollama is preferred', () => {
  assert.equal(DEFAULTS.providerMode, 'auto')
  assert.match(DEFAULTS.ollamaBaseUrl, /^http:\/\/127\.0\.0\.1:11434$/)
  assert.ok(DEFAULTS.ollamaModel.length > 0)
})

test('invalid values are rejected with a readable reason', () => {
  const result = sanitize({
    providerMode: 'sneaky',
    voiceOutput: 'telepathy',
    ollamaBaseUrl: 'file:///etc/passwd',
    autoSpeak: 'yes',
  })
  assert.equal(result.settings.providerMode, DEFAULTS.providerMode)
  assert.equal(result.settings.voiceOutput, DEFAULTS.voiceOutput)
  assert.equal(result.settings.ollamaBaseUrl, DEFAULTS.ollamaBaseUrl)
  assert.equal(result.settings.autoSpeak, DEFAULTS.autoSpeak)
  assert.ok(result.errors.length >= 3)
})

test('numbers are clamped to safe ranges', () => {
  const result = sanitize({
    speechRate: 99,
    speechPitch: 0,
    elevenLabsSpeed: 5,
    contextMessages: 1000,
  })
  assert.equal(result.settings.speechRate, 2)
  assert.equal(result.settings.speechPitch, 0.5)
  assert.equal(result.settings.elevenLabsSpeed, 1.2)
  assert.equal(result.settings.contextMessages, 60)
})

test('only http and https addresses are accepted', () => {
  assert.equal(normalizeBaseUrl('http://192.168.8.18:11434/', 'x'), 'http://192.168.8.18:11434')
  assert.equal(normalizeBaseUrl('https://ollama.example.com', 'x'), 'https://ollama.example.com')
  assert.equal(normalizeBaseUrl('file:///c:/secret', 'x'), 'x')
  assert.equal(normalizeBaseUrl('not a url', 'x'), 'x')
})

test('the wake phrase is not configurable through settings', () => {
  const result = sanitize({ wakePhrase: 'hey computer' })
  assert.equal(result.settings.wakePhrase, undefined)
})

test('settings persist atomically and reload from disk', () => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'aura-settings-'))
  try {
    const store = new SettingsStore({ dir })
    const saved = store.update({ ollamaModel: 'qwen3:1.7b', voiceOutput: 'off', autoSpeak: false })
    assert.equal(saved.errors.length, 0)
    assert.equal(saved.settings.ollamaModel, 'qwen3:1.7b')

    const reopened = new SettingsStore({ dir })
    assert.equal(reopened.get().ollamaModel, 'qwen3:1.7b')
    assert.equal(reopened.get().voiceOutput, 'off')
    assert.equal(reopened.get().autoSpeak, false)
    assert.ok(fs.existsSync(path.join(dir, 'settings.json')))
    assert.equal(fs.readdirSync(dir).filter((name) => name.endsWith('.tmp')).length, 0)
  } finally {
    fs.rmSync(dir, { recursive: true, force: true })
  }
})

test('a corrupt settings file falls back to defaults instead of crashing', () => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'aura-settings-bad-'))
  try {
    fs.writeFileSync(path.join(dir, 'settings.json'), '{not json', 'utf8')
    const store = new SettingsStore({ dir })
    assert.equal(store.get().providerMode, DEFAULTS.providerMode)
  } finally {
    fs.rmSync(dir, { recursive: true, force: true })
  }
})
