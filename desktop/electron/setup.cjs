'use strict'

const { cloudConfig } = require('./providers.cjs')
const { normalizeBaseUrl } = require('./settings.cjs')

/**
 * Collects the first-run checklist.
 *
 * It answers one question — can Aura reply at all — and reports what is still missing. The
 * microphone and the voice are tested from the renderer through the existing `voice:probe` and
 * `tts:speak` calls, so this stays a fast, read-only check that never starts the recognizer.
 */
async function collectSetup({ settings, vault, probeOllama }) {
  const address = normalizeBaseUrl(settings.ollamaBaseUrl, 'http://127.0.0.1:11434')
  const probe = await probeOllama(address)
  const models = Array.isArray(probe.models) ? probe.models : []
  const model = String(settings.ollamaModel ?? '').trim()
  const modelReady = Boolean(probe.reachable) && models.includes(model)
  const cloud = cloudConfig(settings, vault)

  return {
    ollama: {
      address,
      reachable: Boolean(probe.reachable),
      latencyMs: Number(probe.latencyMs) || 0,
      models: models.slice(0, 40),
      model,
      modelReady,
      error: probe.error ?? '',
    },
    cloud: {
      provider: cloud.provider,
      model: cloud.model,
      configured: cloud.ready,
      detail: cloud.ready ? `Key saved for ${cloud.provider}` : cloud.missing,
    },
    voice: {
      output: settings.voiceOutput,
      elevenLabsConfigured: vault.has('elevenlabs.apiKey'),
      systemVoiceName: settings.systemVoiceName || '',
      culture: settings.wakeCulture,
    },
    ready: modelReady || cloud.ready,
  }
}

module.exports = { collectSetup }
