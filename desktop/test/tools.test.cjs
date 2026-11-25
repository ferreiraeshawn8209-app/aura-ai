'use strict'

const assert = require('node:assert/strict')
const fs = require('node:fs')
const os = require('node:os')
const path = require('node:path')
const test = require('node:test')
const {
  ToolRegistry,
  ConfirmationRequired,
  requiresConfirmation,
  sanitizeArgs,
  definitionName,
  RISK,
} = require('../electron/tools.cjs')

async function withRegistry(run) {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'aura-tools-'))
  try {
    const registry = new ToolRegistry({
      dataDir: dir,
      now: () => 1_700_000_000_000,
      systemInfo: () => ({ cpuCount: 8, freeMemoryGb: 4 }),
    })
    // Await the body: deleting the temp folder before an async tool finishes would fail the test.
    return await run(registry, dir)
  } finally {
    fs.rmSync(dir, { recursive: true, force: true })
  }
}

test('every risk except low needs approval', () => {
  assert.equal(requiresConfirmation(RISK.LOW), false)
  for (const risk of [RISK.CONFIRM, RISK.DESTRUCTIVE, RISK.FINANCIAL, RISK.EXTERNAL]) {
    assert.equal(requiresConfirmation(risk), true)
  }
})

test('the registry lists its tools with risk levels and parameters', async () => {
  await withRegistry((registry) => {
    const tools = registry.list()
    assert.ok(tools.length >= 4)
    const byId = Object.fromEntries(tools.map((tool) => [tool.id, tool]))
    assert.equal(byId['clock.now'].risk, 'low')
    assert.equal(byId['clock.now'].requiresConfirmation, false)
    assert.equal(byId['notes.save'].requiresConfirmation, true)
    assert.equal(byId['notes.delete'].risk, 'destructive')
    assert.deepEqual(byId['notes.save'].params.map((param) => param.name), ['text'])
  })
})

test('a read-only tool runs without confirmation', async () => {
  await withRegistry(async (registry) => {
    const result = await registry.run('clock.now')
    assert.equal(result.tool, 'clock.now')
    assert.equal(result.risk, 'low')
    assert.equal(typeof result.result.iso, 'string')
  })
})

test('a consequential tool refuses to run until it is confirmed', async () => {
  await withRegistry(async (registry) => {
    await assert.rejects(
      () => registry.run('notes.save', { text: 'hello' }),
      (error) => error instanceof ConfirmationRequired && error.toolId === 'notes.save' && error.risk === 'confirm',
    )
    await assert.rejects(() => registry.run('notes.save', { text: 'hello' }, { confirmed: 'yes' }), ConfirmationRequired)
    await assert.rejects(() => registry.run('notes.delete', { id: 'x' }), ConfirmationRequired)
  })
})

test('a confirmed note is saved and can then be deleted with confirmation', async () => {
  await withRegistry(async (registry, dir) => {
    const saved = await registry.run('notes.save', { text: 'Remember the milk' }, { confirmed: true })
    assert.equal(saved.result.saved, true)
    const file = path.join(dir, 'notes.json')
    const notes = JSON.parse(fs.readFileSync(file, 'utf8'))
    assert.equal(notes.length, 1)
    assert.equal(notes[0].text, 'Remember the milk')

    const removed = await registry.run('notes.delete', { id: saved.result.id }, { confirmed: true })
    assert.equal(removed.result.removed, true)
    assert.equal(JSON.parse(fs.readFileSync(file, 'utf8')).length, 0)
  })
})

test('deleting a note that does not exist is reported, not silently ignored', async () => {
  await withRegistry(async (registry) => {
    await assert.rejects(
      () => registry.run('notes.delete', { id: 'missing' }, { confirmed: true }),
      /no longer exists/,
    )
  })
})

test('an empty note is refused even when confirmed', async () => {
  await withRegistry(async (registry) => {
    await assert.rejects(() => registry.run('notes.save', { text: '   ' }, { confirmed: true }), /Write the note/)
  })
})

test('definitions use provider-safe names and resolve back to registry ids', async () => {
  await withRegistry((registry) => {
    const definitions = registry.definitions()
    const names = definitions.map((entry) => entry.function.name)
    assert.ok(names.includes('notes_save'))
    assert.ok(names.every((name) => /^[A-Za-z0-9_-]{1,64}$/.test(name)))
    assert.equal(registry.resolve('notes_save').id, 'notes.save')
    assert.equal(registry.resolve('notes.save').id, 'notes.save')
    assert.equal(registry.resolve('shell_exec'), null)

    const save = definitions.find((entry) => entry.function.name === 'notes_save')
    assert.deepEqual(save.function.parameters.required, ['text'])
    assert.equal(save.function.parameters.properties.text.type, 'string')
    assert.equal(save.function.parameters.additionalProperties, false)
    assert.equal(definitionName('notes.save'), 'notes_save')
  })
})

test('model arguments are reduced to the declared parameters', async () => {
  await withRegistry(async (registry, dir) => {
    const saved = await registry.run(
      'notes.save',
      { text: '  keep me  ', extra: 'ignored', nested: { a: 1 } },
      { confirmed: true },
    )
    assert.equal(saved.result.saved, true)
    const notes = JSON.parse(fs.readFileSync(path.join(dir, 'notes.json'), 'utf8'))
    assert.equal(notes[0].text, 'keep me')

    const clamped = await registry.run('notes.save', { text: 'x'.repeat(5000) }, { confirmed: true })
    assert.equal(clamped.result.saved, true)
    const after = JSON.parse(fs.readFileSync(path.join(dir, 'notes.json'), 'utf8'))
    assert.equal(after[0].text.length, 2000)

    await assert.rejects(() => registry.run('notes.delete', {}, { confirmed: true }), /"id" is required/)
    await assert.rejects(() => registry.run('notes.delete', ['x'], { confirmed: true }), /must be an object/)
    await assert.rejects(() => registry.run('notes.save', { text: 'x' }, { confirmed: 'yes' }), ConfirmationRequired)
  })
})

test('sanitizeArgs coerces scalar values and clamps long text', () => {
  const tool = { id: 'demo', name: 'Demo', params: [{ name: 'count', required: true }, { name: 'note' }] }
  assert.deepEqual(sanitizeArgs(tool, { count: 3, note: true }), { count: '3', note: 'true' })
  assert.deepEqual(sanitizeArgs(tool, { count: 1, unknown: 'x' }), { count: '1' })
  assert.throws(() => sanitizeArgs(tool, {}), /"count" is required/)
  assert.throws(() => sanitizeArgs(tool, 'nope'), /must be an object/)
})

test('an unknown tool cannot be run', async () => {
  await withRegistry(async (registry) => {
    await assert.rejects(() => registry.run('shell.exec', {}, { confirmed: true }), /not available/)
  })
})

test('a financial tool stays unapproved without explicit confirmation', async () => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'aura-tools-fin-'))
  try {
    const registry = new ToolRegistry({ dataDir: dir })
    let ran = false
    registry.register({
      id: 'payments.send',
      name: 'Send a payment',
      description: 'Moves money.',
      risk: RISK.FINANCIAL,
      run: () => {
        ran = true
        return { sent: true }
      },
    })
    await assert.rejects(() => registry.run('payments.send', { amount: 10 }), ConfirmationRequired)
    assert.equal(ran, false)
    const result = await registry.run('payments.send', { amount: 10 }, { confirmed: true })
    assert.equal(result.risk, 'financial')
    assert.equal(ran, true)
  } finally {
    fs.rmSync(dir, { recursive: true, force: true })
  }
})
