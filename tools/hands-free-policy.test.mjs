import assert from 'node:assert/strict'
import test from 'node:test'
import { isLikelySpeechEcho, selectCommandAlternative } from '../app/hands-free-policy.ts'
import { simpleArithmeticAnswer } from '../app/simple-arithmetic.ts'

test('prefers a complete local arithmetic command over a garbled top hypothesis', () => {
  assert.equal(
    selectCommandAlternative(
      ['was fabulous far', 'what is five plus five', 'what is five times'],
      (candidate) => simpleArithmeticAnswer(candidate) !== null,
    ),
    'what is five plus five',
  )
})

test('keeps the browser ranked choice when no deterministic command matches', () => {
  assert.equal(
    selectCommandAlternative(['check the weather tomorrow', 'tell me about the weather'], () => false),
    'check the weather tomorrow',
  )
})

test('ignores blank alternatives and returns null for an empty result', () => {
  assert.equal(selectCommandAlternative(['  ', 'what is 5 plus 5'], () => false), 'what is 5 plus 5')
  assert.equal(selectCommandAlternative([], () => false), null)
})

test('filters short multiword fragments of Aura speech as microphone echo', () => {
  assert.equal(isLikelySpeechEcho("I'm on it.", 'on it'), true)
  assert.equal(isLikelySpeechEcho('All systems operational.', 'all systems'), true)
})

test('keeps one-word interruptions and unrelated speech available', () => {
  assert.equal(isLikelySpeechEcho("I'm on it.", 'it'), false)
  assert.equal(isLikelySpeechEcho("I'm on it.", 'open settings'), false)
})
