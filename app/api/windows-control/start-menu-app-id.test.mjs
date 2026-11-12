import assert from 'node:assert/strict'
import test from 'node:test'
import { startMenuAppFolderTarget } from './start-menu-app-id.ts'

test('creates AppsFolder targets for package-style Start menu app IDs', () => {
  assert.equal(
    startMenuAppFolderTarget('Microsoft.WindowsCalculator_8wekyb3d8bbwe!App'),
    'shell:AppsFolder\\Microsoft.WindowsCalculator_8wekyb3d8bbwe!App',
  )
})

test('accepts the registered Windows executable ID format used by Notepad', () => {
  assert.equal(
    startMenuAppFolderTarget('{1AC14E77-02E7-4E5D-B744-2EB1AE5198B7}\\notepad.exe'),
    'shell:AppsFolder\\{1AC14E77-02E7-4E5D-B744-2EB1AE5198B7}\\notepad.exe',
  )
})

test('rejects arbitrary paths and shell syntax', () => {
  assert.equal(startMenuAppFolderTarget('C:\\Windows\\System32\\notepad.exe'), null)
  assert.equal(startMenuAppFolderTarget('{00000000-0000-0000-0000-000000000000}\\..\\cmd.exe'), null)
  assert.equal(startMenuAppFolderTarget('notepad.exe & calc.exe'), null)
})
