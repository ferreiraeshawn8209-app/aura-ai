import assert from 'node:assert/strict'
import test from 'node:test'
import { fileWindowTitleMatches } from './open-file-verification.ts'

test('recognizes a filename as a standalone window title or app-title segment', () => {
  assert.equal(fileWindowTitleMatches('requirements.txt', 'requirements.txt'), true)
  assert.equal(fileWindowTitleMatches('requirements.txt - Notepad', 'requirements.txt'), true)
  assert.equal(fileWindowTitleMatches('requirements.txt — Visual Studio Code', 'requirements.txt'), true)
})

test('does not match unrelated, partial, or empty window titles', () => {
  assert.equal(fileWindowTitleMatches('Untitled - Notepad', 'requirements.txt'), false)
  assert.equal(fileWindowTitleMatches('my-requirements.txt - Notepad', 'requirements.txt'), false)
  assert.equal(fileWindowTitleMatches('Notepad', ''), false)
})
