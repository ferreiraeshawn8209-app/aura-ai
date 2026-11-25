'use strict'

const assert = require('node:assert/strict')
const fs = require('node:fs')
const os = require('node:os')
const path = require('node:path')
const test = require('node:test')
const { WakeSession, matchesWakePhrase, commandAfterWake, isSleepCommand } = require('../electron/wake.cjs')

test('the three-syllable wake phrase is recognised with its usual variants', () => {
  for (const phrase of ['yo, yo, yo', 'Yo yo yo', 'yo yo yo!', 'yoh yoh yoh', 'you you you', 'yoyoyo']) {
    assert.equal(matchesWakePhrase(phrase), true, `${phrase} should wake Aura`)
  }
})

test('ordinary speech does not wake Aura', () => {
  for (const phrase of ['yo', 'yo yo', 'hey aura', 'you know', 'hello there', 'okay']) {
    assert.equal(matchesWakePhrase(phrase), false, `${phrase} must not wake Aura`)
  }
})

test('the command after the wake phrase is extracted', () => {
  assert.equal(commandAfterWake('yo, yo, yo what time is it'), 'what time is it')
  assert.equal(commandAfterWake('Yo yo yo, check the local model'), 'check the local model')
  assert.equal(commandAfterWake('yo, yo, yo'), '')
})

test('sleep commands are detected', () => {
  assert.equal(isSleepCommand('go to sleep'), true)
  assert.equal(isSleepCommand('stand down'), true)
  assert.equal(isSleepCommand("that's all"), true)
  assert.equal(isSleepCommand('what is the time'), false)
})

test('waking answers with the established acknowledgement and no command', () => {
  const session = new WakeSession({ acknowledgement: "I'll be back", now: () => 0 })
  const decision = session.handleFinal('yo, yo, yo')
  assert.equal(decision.action, 'wake')
  assert.equal(decision.command, '')
  assert.equal(decision.reply, "I'll be back")
  assert.equal(session.state, 'awake')
})

test('a wake phrase and a command in one utterance run the command', () => {
  const session = new WakeSession({ now: () => 0 })
  const decision = session.handleFinal('yo, yo, yo what is the system status')
  assert.equal(decision.action, 'wake-command')
  assert.equal(decision.command, 'what is the system status')
  assert.equal(decision.reply, "I'll be back")
})

test('once awake, plain speech is treated as a command until sleep', () => {
  let clock = 0
  const session = new WakeSession({ acknowledgement: 'Understood', now: () => clock })
  session.handleFinal('yo, yo, yo')
  clock = 1_000
  const command = session.handleFinal('summarise today')
  assert.equal(command.action, 'command')
  assert.equal(command.command, 'summarise today')

  clock = 2_000
  const sleep = session.handleFinal('go to sleep')
  assert.equal(sleep.action, 'sleep')
  assert.equal(session.state, 'sleeping')

  clock = 3_000
  assert.equal(session.handleFinal('anything else').action, 'ignore')
})

test('an idle session goes back to sleep and needs the phrase again', () => {
  let clock = 0
  const session = new WakeSession({ idleMs: 60_000, now: () => clock })
  session.handleFinal('yo, yo, yo')
  clock = 120_001
  assert.equal(session.handleFinal('are you there').action, 'ignore')
  assert.equal(session.state, 'sleeping')
  assert.equal(session.handleFinal('yo, yo, yo').action, 'wake')
})

test('empty transcripts are ignored', () => {
  const session = new WakeSession()
  assert.equal(session.handleFinal('   ').action, 'ignore')
  assert.equal(session.handleFinal(null).action, 'ignore')
})
