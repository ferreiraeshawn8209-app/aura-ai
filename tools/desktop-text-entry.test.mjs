import assert from 'node:assert/strict'
import test from 'node:test'
import { parseDesktopTypeCommand } from '../app/api/windows-control/desktop-type-command.ts'
import { validateDesktopTextEntry } from '../app/api/windows-control/desktop-text-entry.ts'

test('parses an explicit quoted field-fill request without changing the text', () => {
  assert.deepEqual(parseDesktopTypeCommand('Type "Hi there!\nSecond line" into "Message" field in "WhatsApp"'), {
    action: 'type_into_field',
    text: 'Hi there!\nSecond line',
    fieldName: 'Message',
    windowTitle: 'WhatsApp',
  })
})

test('does not interpret unquoted, ambiguous, or control-character commands as field input', () => {
  for (const request of [
    'Type send now into WhatsApp',
    'Type "hello" into "Message" field in "WhatsApp" and send it',
    'Type "bad\u0000text" into "Message" field in "WhatsApp"',
  ]) {
    assert.equal(parseDesktopTypeCommand(request), null)
  }
})

test('validates named fields and preserves ordinary multiline text', () => {
  assert.deepEqual(validateDesktopTextEntry({
    windowTitle: 'WhatsApp',
    fieldName: 'Message',
    text: 'Hello\nHow are you?',
  }), {
    ok: true,
    value: { windowTitle: 'WhatsApp', fieldName: 'Message', text: 'Hello\nHow are you?' },
  })
})

test('rejects empty, oversized, and unsafe field-entry values', () => {
  for (const payload of [
    { windowTitle: '', fieldName: 'Message', text: 'Hi' },
    { windowTitle: 'WhatsApp', fieldName: '', text: 'Hi' },
    { windowTitle: 'WhatsApp', fieldName: 'Message', text: '' },
    { windowTitle: 'WhatsApp', fieldName: 'Message', text: 'x'.repeat(4001) },
    { windowTitle: 'WhatsApp', fieldName: 'Message', text: 'x\u0007' },
  ]) {
    assert.equal(validateDesktopTextEntry(payload).ok, false)
  }
})
