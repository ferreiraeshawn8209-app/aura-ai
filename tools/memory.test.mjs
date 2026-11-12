import assert from 'node:assert/strict'
import test from 'node:test'
import { extractMemoryCandidate, parseSavedMemories, relevantMemories, upsertMemory } from '../app/memory.ts'

test('saves explicit memories and clear personal preferences', () => {
  assert.deepEqual(extractMemoryCandidate('Remember that my business uses Zoho.'), {
    text: 'my business uses Zoho', explicit: true,
  })
  assert.deepEqual(extractMemoryCandidate('I prefer a deep Austrian male voice'), {
    text: 'I prefer a deep Austrian male voice', explicit: false,
  })
  assert.deepEqual(extractMemoryCandidate('My business uses Zoho'), {
    text: 'My business uses Zoho', explicit: false,
  })
  assert.equal(extractMemoryCandidate(`Remember that ${'a'.repeat(400)}`)?.text.length, 400)
  assert.equal(extractMemoryCandidate('What is the weather?'), null)
})

test('does not persist credentials or oversized memory entries', () => {
  assert.equal(extractMemoryCandidate('Remember my API key is sk-test-value'), null)
  assert.equal(upsertMemory([], 'My password is not a memory', 1).length, 0)
  assert.equal(parseSavedMemories([{ id: 'bad', text: 'my access token is abc', updatedAt: 1 }]).length, 0)
})

test('upserts duplicate facts and ranks relevant memories', () => {
  const first = upsertMemory([], 'I prefer an Austrian voice', 10)
  const refreshed = upsertMemory(first, 'i prefer an austrian voice', 20)
  const memories = upsertMemory(refreshed, 'My business uses Zoho', 15)
  assert.equal(memories.length, 2)
  assert.equal(memories.find((memory) => memory.text.toLowerCase().includes('austrian'))?.updatedAt, 20)
  assert.equal(relevantMemories('Which voice do I prefer?', memories)[0].text, 'I prefer an Austrian voice')
})
