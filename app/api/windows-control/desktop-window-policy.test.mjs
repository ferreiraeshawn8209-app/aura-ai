import assert from 'node:assert/strict'
import test from 'node:test'
import { removeApplicationFrameHostDuplicates } from './desktop-window-policy.ts'

const window = (title, processName, processId) => ({
  title,
  processName,
  processId,
  windowHandle: processId * 100,
})

test('prefers the app-owned UWP window over its ApplicationFrameHost duplicate', () => {
  const result = removeApplicationFrameHostDuplicates([
    window('Calculator', 'ApplicationFrameHost', 10),
    window('Calculator', 'CalculatorApp', 11),
  ])

  assert.deepEqual(result.map(({ processName }) => processName), ['CalculatorApp'])
})

test('preserves ambiguous same-title windows when there is no host duplicate', () => {
  const input = [window('Untitled - Notepad', 'notepad', 10), window('Untitled - Notepad', 'notepad', 11)]

  assert.deepEqual(removeApplicationFrameHostDuplicates(input), input)
})

test('leaves a unique window unchanged', () => {
  const input = [window('Ollama', 'ollama app', 10)]

  assert.deepEqual(removeApplicationFrameHostDuplicates(input), input)
})
