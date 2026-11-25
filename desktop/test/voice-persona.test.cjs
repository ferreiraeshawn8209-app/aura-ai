'use strict'

const assert = require('node:assert/strict')
const test = require('node:test')
const { buildSpeechRequest, clampSpeed, MAX_TEXT_LENGTH, ElevenLabsError } = require('../electron/elevenlabs.cjs')
const { systemPrompt, buildMessages } = require('../electron/persona.cjs')

test('the ElevenLabs request matches the existing Aura route', () => {
  const request = buildSpeechRequest({ text: '  Understood.  ', voiceId: 'abc123def456', speed: 1.1 })
  assert.match(request.url, /^https:\/\/api\.elevenlabs\.io\/v1\/text-to-speech\/abc123def456\?output_format=mp3_44100_128$/)
  assert.equal(request.body.model_id, 'eleven_flash_v2_5')
  assert.equal(request.body.text, 'Understood.')
  assert.equal(request.body.voice_settings.speed, 1.1)
})

test('speed is clamped to the supported range', () => {
  assert.equal(clampSpeed(0.1), 0.7)
  assert.equal(clampSpeed(9), 1.2)
  assert.equal(clampSpeed('nonsense'), 1)
})

test('invalid speech requests are refused with a readable message', () => {
  assert.throws(() => buildSpeechRequest({ text: '', voiceId: 'abc123def456' }), ElevenLabsError)
  assert.throws(() => buildSpeechRequest({ text: 'hi', voiceId: 'x' }), /Choose one of your ElevenLabs voices/)
  assert.throws(
    () => buildSpeechRequest({ text: 'x'.repeat(MAX_TEXT_LENGTH + 1), voiceId: 'abc123def456' }),
    /too long/,
  )
})

test('the system prompt keeps the Aura/T1000 identity and the approval rule', () => {
  const prompt = systemPrompt({ settings: { acknowledgement: "I'll be back" }, tools: [{ id: 'notes.save', risk: 'confirm' }] })
  assert.match(prompt, /Aura/)
  assert.match(prompt, /T1000/)
  assert.match(prompt, /I'll be back/)
  assert.match(prompt, /explicit approval/)
  assert.match(prompt, /notes\.save/)
  assert.match(prompt, /Never reveal API keys/)
})

test('message building keeps the system prompt and the newest turns only', () => {
  const conversation = {
    messages: Array.from({ length: 40 }, (_value, index) => ({
      role: index % 2 === 0 ? 'user' : 'assistant',
      content: `message ${index}`,
    })),
  }
  const messages = buildMessages({ conversation, settings: { contextMessages: 6 } })
  assert.equal(messages[0].role, 'system')
  assert.equal(messages.length, 7)
  assert.equal(messages[messages.length - 1].content, 'message 39')
  assert.equal(messages[1].content, 'message 34')
})

test('message building skips empty turns and respects the character budget', () => {
  const conversation = {
    messages: [
      { role: 'user', content: 'old ' + 'x'.repeat(9_000) },
      { role: 'assistant', content: '   ' },
      { role: 'user', content: 'recent' },
    ],
  }
  const messages = buildMessages({ conversation, settings: { contextMessages: 24 }, maxChars: 1_000 })
  assert.deepEqual(messages.map((message) => message.role), ['system', 'user'])
  assert.equal(messages[1].content, 'recent')
})
