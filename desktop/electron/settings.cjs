'use strict'

const path = require('node:path')
const { readJson, writeJsonAtomic } = require('./atomic.cjs')

const PROVIDER_MODES = Object.freeze(['auto', 'local', 'cloud'])
const CLOUD_PROVIDERS = Object.freeze(['openrouter', 'ollama-cloud'])
const VOICE_OUTPUTS = Object.freeze(['system', 'elevenlabs', 'off'])

/** The owner's established wake phrase. Not configurable, and never replaced silently. */
const WAKE_PHRASE = 'yo, yo, yo'
/** The owner's established pre-action acknowledgement. */
const DEFAULT_ACKNOWLEDGEMENT = "I'll be back"

const DEFAULTS = Object.freeze({
  providerMode: 'auto',
  cloudProvider: 'openrouter',
  ollamaBaseUrl: 'http://127.0.0.1:11434',
  ollamaModel: 'qwen3:4b-q4_K_M',
  cloudModel: 'openrouter/auto',
  ollamaCloudModel: '',
  voiceOutput: 'system',
  systemVoiceName: '',
  speechRate: 1,
  speechPitch: 1,
  elevenLabsVoiceId: '',
  elevenLabsSpeed: 1,
  autoSpeak: true,
  handsFreeOnStart: false,
  acknowledgement: DEFAULT_ACKNOWLEDGEMENT,
  contextMessages: 24,
  closeToTray: true,
  launchAtLogin: false,
  wakeCulture: 'en-US',
})

function clampNumber(value, min, max, fallback) {
  const number = typeof value === 'number' ? value : Number(value)
  if (!Number.isFinite(number)) return fallback
  return Math.min(max, Math.max(min, number))
}

/** Accept only http(s) URLs, without a trailing slash, so a typo cannot become a file path. */
function normalizeBaseUrl(value, fallback) {
  if (typeof value !== 'string') return fallback
  try {
    const url = new URL(value.trim())
    if (url.protocol !== 'http:' && url.protocol !== 'https:') return fallback
    return `${url.origin}${url.pathname.replace(/\/+$/, '')}`
  } catch {
    return fallback
  }
}

function cleanString(value, maxLength, fallback = '') {
  if (typeof value !== 'string') return fallback
  const trimmed = value.trim()
  if (!trimmed) return fallback
  return trimmed.slice(0, maxLength)
}

/**
 * Validate a settings patch against [base].
 *
 * Unknown keys are ignored, wrong types fall back to the current value, and every rejected field
 * is reported so the Settings screen can explain what was not saved. No secret ever lives here;
 * API keys are handled by the encrypted vault.
 */
function sanitize(input, base = DEFAULTS) {
  const errors = []
  const next = { ...DEFAULTS, ...base }
  if (!input || typeof input !== 'object' || Array.isArray(input)) {
    return { settings: next, errors: ['Settings must be an object.'] }
  }

  const enumField = (key, allowed) => {
    if (input[key] === undefined) return
    if (allowed.includes(input[key])) next[key] = input[key]
    else errors.push(`${key} must be one of: ${allowed.join(', ')}.`)
  }

  enumField('providerMode', PROVIDER_MODES)
  enumField('cloudProvider', CLOUD_PROVIDERS)
  enumField('voiceOutput', VOICE_OUTPUTS)

  if (input.ollamaBaseUrl !== undefined) {
    const url = normalizeBaseUrl(input.ollamaBaseUrl, next.ollamaBaseUrl)
    if (url === next.ollamaBaseUrl && input.ollamaBaseUrl.trim() !== next.ollamaBaseUrl) {
      errors.push('The Ollama address must be an http:// or https:// URL.')
    }
    next.ollamaBaseUrl = url
  }
  if (input.ollamaModel !== undefined) next.ollamaModel = cleanString(input.ollamaModel, 180, next.ollamaModel)
  if (input.cloudModel !== undefined) next.cloudModel = cleanString(input.cloudModel, 180, next.cloudModel)
  if (input.ollamaCloudModel !== undefined) next.ollamaCloudModel = cleanString(input.ollamaCloudModel, 180, '')
  if (input.systemVoiceName !== undefined) next.systemVoiceName = cleanString(input.systemVoiceName, 180, '')
  if (input.elevenLabsVoiceId !== undefined) {
    const id = cleanString(input.elevenLabsVoiceId, 100, '')
    if (id && !/^[A-Za-z0-9_-]{6,100}$/.test(id)) errors.push('That ElevenLabs voice ID is not valid.')
    else next.elevenLabsVoiceId = id
  }
  if (input.acknowledgement !== undefined) {
    const acknowledgement = cleanString(input.acknowledgement, 160, DEFAULT_ACKNOWLEDGEMENT)
    next.acknowledgement = acknowledgement || DEFAULT_ACKNOWLEDGEMENT
  }
  if (input.wakeCulture !== undefined) {
    const culture = cleanString(input.wakeCulture, 20, next.wakeCulture)
    next.wakeCulture = /^[a-z]{2}-[A-Z]{2}$/.test(culture) ? culture : next.wakeCulture
  }

  if (input.speechRate !== undefined) next.speechRate = clampNumber(input.speechRate, 0.5, 2, next.speechRate)
  if (input.speechPitch !== undefined) next.speechPitch = clampNumber(input.speechPitch, 0.5, 2, next.speechPitch)
  if (input.elevenLabsSpeed !== undefined) next.elevenLabsSpeed = clampNumber(input.elevenLabsSpeed, 0.7, 1.2, next.elevenLabsSpeed)
  if (input.contextMessages !== undefined) {
    next.contextMessages = Math.round(clampNumber(input.contextMessages, 4, 60, next.contextMessages))
  }

  for (const key of ['autoSpeak', 'handsFreeOnStart', 'closeToTray', 'launchAtLogin']) {
    if (input[key] === undefined) continue
    if (typeof input[key] !== 'boolean') errors.push(`${key} must be true or false.`)
    else next[key] = input[key]
  }

  return { settings: next, errors }
}

class SettingsStore {
  constructor({ dir, fsModule } = {}) {
    this.filePath = path.join(dir, 'settings.json')
    this.fsModule = fsModule
    this.current = this.load()
  }

  load() {
    const stored = readJson(this.filePath, {}, this.fsModule)
    return sanitize(stored, DEFAULTS).settings
  }

  get() {
    return { ...this.current }
  }

  update(patch) {
    const { settings, errors } = sanitize(patch, this.current)
    this.current = settings
    writeJsonAtomic(this.filePath, settings, this.fsModule)
    return { settings: this.get(), errors }
  }
}

module.exports = {
  DEFAULTS,
  WAKE_PHRASE,
  DEFAULT_ACKNOWLEDGEMENT,
  PROVIDER_MODES,
  CLOUD_PROVIDERS,
  VOICE_OUTPUTS,
  sanitize,
  normalizeBaseUrl,
  SettingsStore,
}
