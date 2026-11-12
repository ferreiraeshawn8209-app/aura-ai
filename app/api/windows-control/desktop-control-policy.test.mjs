import assert from 'node:assert/strict'
import test from 'node:test'
import { createRequire } from 'node:module'
import ts from 'typescript'
import fs from 'node:fs'

const require = createRequire(import.meta.url)
const source = fs.readFileSync(new URL('./desktop-control-policy.ts', import.meta.url), 'utf8')
const javascript = ts.transpile(source, { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2022 })
const module = { exports: {} }
new Function('require', 'module', 'exports', javascript)(require, module, module.exports)
const { hasConfirmedSensitiveDesktopControl, isDesktopControlConfirmationReply, isSensitiveDesktopControl, validateDesktopControlTarget } = module.exports

test('validates one exact, visible desktop control target', () => {
  assert.deepEqual(validateDesktopControlTarget({ windowTitle: 'Notepad', controlName: 'Save', controlType: 'Button' }), {
    ok: true,
    value: { windowTitle: 'Notepad', controlName: 'Save', controlType: 'Button' },
  })
  assert.equal(validateDesktopControlTarget({ windowTitle: '', controlName: 'Open' }).ok, false)
  assert.equal(validateDesktopControlTarget({ windowTitle: 'App', controlName: 'Open', controlType: 'Text' }).ok, false)
})

test('identifies consequential controls that need separate confirmation', () => {
  assert.equal(isSensitiveDesktopControl('Send message'), true)
  assert.equal(isSensitiveDesktopControl('Delete account'), true)
  assert.equal(isSensitiveDesktopControl('Search'), false)
  assert.equal(isSensitiveDesktopControl('Open settings'), false)
})

test('requires an explicit yes after a prompt naming the exact window and control', () => {
  const target = { windowTitle: 'Client Mail', controlName: 'Send message' }
  assert.equal(hasConfirmedSensitiveDesktopControl([
    { role: 'assistant', content: 'Please confirm: activate Send message in Client Mail to send this email.' },
    { role: 'user', content: 'Yes, please.' },
  ], target), true)
  assert.equal(hasConfirmedSensitiveDesktopControl([
    { role: 'assistant', content: 'Please confirm: activate Delete account in Client Mail.' },
    { role: 'user', content: 'Yes, please.' },
  ], target), false)
  assert.equal(hasConfirmedSensitiveDesktopControl([
    { role: 'assistant', content: 'Please confirm: activate Send message in Client Mail.' },
    { role: 'user', content: 'Maybe later.' },
  ], target), false)
  assert.equal(hasConfirmedSensitiveDesktopControl([
    { role: 'user', content: 'Send message in Client Mail.' },
  ], target), false)
})

test('recognizes a short confirmation as a desktop task only after Aura asked for it', () => {
  assert.equal(isDesktopControlConfirmationReply([
    { role: 'assistant', content: 'Please confirm: activate Send in Mail.' },
  ], 'Yes.'), true)
  assert.equal(isDesktopControlConfirmationReply([
    { role: 'assistant', content: 'I found the mail window.' },
  ], 'Yes.'), false)
})
