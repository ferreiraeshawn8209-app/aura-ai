import assert from 'node:assert/strict'
import test from 'node:test'
import { createRequire } from 'node:module'
import fs from 'node:fs'
import ts from 'typescript'

const require = createRequire(import.meta.url)

function loadTypeScriptModule(relativePath) {
  const source = fs.readFileSync(new URL(relativePath, import.meta.url), 'utf8')
  const javascript = ts.transpile(source, { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2022 })
  const module = { exports: {} }
  new Function('require', 'module', 'exports', javascript)(require, module, module.exports)
  return module.exports
}

const { simpleArithmeticAnswer } = loadTypeScriptModule('./simple-arithmetic.ts')
const { BargeInPartialGuard, matchWakePhrase, RecentSpeechEchoGuard, selectWakeAlternative } = loadTypeScriptModule('./hands-free-policy.ts')
const { resolveProviderKey } = loadTypeScriptModule('./provider-key-precedence.ts')

test('provider key resolution prefers the configured PC key and requests stale browser cleanup', () => {
  assert.deepEqual(resolveProviderKey(true, 'stale-tab-key', 'stale-legacy-key'), {
    key: '', source: 'server', clearBrowserCopies: true,
  })
})

test('provider key resolution prefers the active tab over a legacy browser key', () => {
  assert.deepEqual(resolveProviderKey(false, 'current-tab-key', 'legacy-key'), {
    key: 'current-tab-key', source: 'session', clearBrowserCopies: false,
  })
})

test('provider key resolution migrates a legacy key only when no newer key exists', () => {
  assert.deepEqual(resolveProviderKey(false, '', 'legacy-key'), {
    key: 'legacy-key', source: 'legacy', clearBrowserCopies: false,
  })
  assert.deepEqual(resolveProviderKey(false, '', ''), {
    key: '', source: 'none', clearBrowserCopies: false,
  })
})

test('recognizes common spoken-number alternatives inside arithmetic only', () => {
  assert.equal(simpleArithmeticAnswer('fine plus five'), '10')
  assert.equal(simpleArithmeticAnswer('tree times too'), '6')
  assert.equal(simpleArithmeticAnswer('ate minus won'), '7')
  assert.equal(simpleArithmeticAnswer('I had a fine day'), null)
})

test('keeps the wake phrase and sends a misheard arithmetic request to the local answer route', () => {
  const transcript = selectWakeAlternative(
    ['yo yo yo', 'Yo, yo, yo, what is fine plus five?'],
    false,
    (command) => simpleArithmeticAnswer(command) !== null,
  )
  assert.equal(transcript, 'Yo, yo, yo, what is fine plus five?')

  const wakeMatch = matchWakePhrase(transcript)
  assert.ok(wakeMatch)
  const command = transcript.slice(wakeMatch.index + wakeMatch[0].length).replace(/^[\s,.:;!?-]+/, '').trim()
  assert.equal(simpleArithmeticAnswer(command), '10')
})

test('keeps browser confidence order for complete wake transcripts', () => {
  assert.equal(
    selectWakeAlternative([
      'Yo, yo, yo, what is five plus five?',
      'Yo, yo, yo, I need you to tell me what is five plus five?',
    ], false),
    'Yo, yo, yo, what is five plus five?',
  )
})

test('stops browser speech after stable non-echo interim recognition', () => {
  const guard = new BargeInPartialGuard()
  assert.equal(guard.shouldPauseFor('The answer is thirty seconds.', 'stop'), false)
  assert.equal(guard.shouldPauseFor('The answer is thirty seconds.', 'stop talking'), true)
})

test('does not interrupt browser speech for echoed or unstable interim recognition', () => {
  const guard = new BargeInPartialGuard()
  assert.equal(guard.shouldPauseFor('I can help with that now.', 'I can help'), false)
  assert.equal(guard.shouldPauseFor('I can help with that now.', 'I can help with that'), false)
  assert.equal(guard.shouldPauseFor('I can help with that now.', 'help'), false)
  assert.equal(guard.shouldPauseFor('I can help with that now.', 'um'), false)
  assert.equal(guard.shouldPauseFor('I can help with that now.', 'um'), false)
  assert.equal(guard.shouldPauseFor('I can help with that now.', 'the weather'), false)
  assert.equal(guard.shouldPauseFor('I can help with that now.', 'turn it down'), false)
})

test('filters delayed final speech echoes briefly after Aura stops speaking', () => {
  const guard = new RecentSpeechEchoGuard()
  guard.remember('I can help with that now.', 1_000, 2_000)
  assert.equal(guard.isEcho('help with that', 1_500), true)
  assert.equal(guard.isEcho('what time is it', 1_500), false)
  assert.equal(guard.isEcho('help with that', 3_001), false)
})

