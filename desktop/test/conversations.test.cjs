'use strict'

const assert = require('node:assert/strict')
const fs = require('node:fs')
const os = require('node:os')
const path = require('node:path')
const test = require('node:test')
const { ConversationStore, titleFrom } = require('../electron/conversations.cjs')

function withStore(run) {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'aura-conversations-'))
  let counter = 0
  try {
    const store = new ConversationStore({
      dir,
      now: () => 1_000 + counter++,
      idFactory: () => `conv-${String(counter).padStart(6, '0')}-test`,
    })
    return run(store, dir)
  } finally {
    fs.rmSync(dir, { recursive: true, force: true })
  }
}

test('a conversation is created, appended and read back', () => {
  withStore((store) => {
    const conversation = store.create()
    assert.equal(conversation.messages.length, 0)

    store.append(conversation.id, { role: 'user', content: 'What is the time?' })
    const saved = store.append(conversation.id, { role: 'assistant', content: 'It is noon.', provider: 'ollama', model: 'qwen3', latencyMs: 42 })

    assert.equal(saved.messages.length, 2)
    assert.equal(saved.title, 'What is the time?')
    assert.equal(saved.messages[1].provider, 'ollama')
    assert.equal(saved.messages[1].latencyMs, 42)
  })
})

test('the list is newest first and carries a preview', () => {
  withStore((store) => {
    const first = store.create('First')
    const second = store.create('Second')
    store.append(first.id, { role: 'user', content: 'older' })
    store.append(second.id, { role: 'user', content: 'newer' })
    const list = store.list()
    assert.equal(list.length, 2)
    assert.equal(list[0].id, second.id)
    assert.equal(list[0].preview, 'newer')
  })
})

test('search matches titles and message bodies', () => {
  withStore((store) => {
    const a = store.create('Groceries')
    const b = store.create('Code review')
    store.append(b.id, { role: 'user', content: 'Check the migration for the lease table' })

    assert.equal(store.search('grocer').length, 1)
    assert.equal(store.search('grocer')[0].id, a.id)
    assert.equal(store.search('migration').length, 1)
    assert.equal(store.search('migration')[0].id, b.id)
    assert.equal(store.search('').length, 2)
  })
})

test('renaming and deleting work and deletion is real', () => {
  withStore((store, dir) => {
    const conversation = store.create('Old name')
    store.rename(conversation.id, 'New name')
    assert.equal(store.get(conversation.id).title, 'New name')

    store.remove(conversation.id)
    assert.throws(() => store.get(conversation.id), /could not be read/)
    assert.equal(fs.readdirSync(dir).filter((name) => name.endsWith('.json')).length, 0)
  })
})

test('path traversal and malformed ids are refused', () => {
  withStore((store) => {
    assert.throws(() => store.get('../../secrets'), /not valid/)
    assert.throws(() => store.append('short', { role: 'user', content: 'x' }), /not valid/)
  })
})

test('a corrupt conversation file is skipped instead of breaking the list', () => {
  withStore((store, dir) => {
    store.create('Good')
    fs.writeFileSync(path.join(dir, 'broken-file-0001.json'), '{oops', 'utf8')
    const list = store.list()
    assert.equal(list.length, 1)
    assert.equal(list[0].title, 'Good')
  })
})

test('titles are trimmed and bounded', () => {
  assert.equal(titleFrom('  hello   world  '), 'hello world')
  assert.equal(titleFrom(''), 'New conversation')
  assert.ok(titleFrom('x'.repeat(200)).length <= 64)
})

test('an oversized message is refused rather than truncated silently', () => {
  withStore((store) => {
    const conversation = store.create()
    assert.throws(() => store.append(conversation.id, { role: 'user', content: 'x'.repeat(120_001) }), /too long/)
    assert.throws(() => store.append(conversation.id, { role: 'system', content: '' }), /empty/)
  })
})
