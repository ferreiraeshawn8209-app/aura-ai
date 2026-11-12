import assert from 'node:assert/strict'
import { mkdtemp, mkdir, rm, writeFile } from 'node:fs/promises'
import os from 'node:os'
import path from 'node:path'
import test from 'node:test'
import { desktopFileCommand } from '../app/api/windows-control/desktop-file-command.ts'
import { isPathWithinRoot, normalizeUserFileScope, resolveUserRelativePath, searchUserFiles } from '../app/api/windows-control/user-files.ts'

test('parses scoped searches and file opens as local desktop commands', () => {
  assert.deepEqual(desktopFileCommand('Find invoice in Documents'), {
    action: 'search_files', folder: 'documents', query: 'invoice',
  })
  assert.deepEqual(desktopFileCommand('Please open file Q4 report.pdf from Downloads folder'), {
    action: 'open_file', folder: 'downloads', relativePath: 'Q4 report.pdf',
  })
  assert.deepEqual(desktopFileCommand('Find file invoice on my PC'), {
    action: 'search_files', folder: 'all', query: 'invoice',
  })
  assert.deepEqual(desktopFileCommand('Search my files for passport'), {
    action: 'search_files', folder: 'all', query: 'passport',
  })
  assert.equal(desktopFileCommand('Search the web for invoice templates'), null)
})

test('normalizes only known user file folders', () => {
  assert.equal(normalizeUserFileScope(' Downloads '), 'downloads')
  assert.equal(normalizeUserFileScope('all'), 'all')
  assert.equal(normalizeUserFileScope('C:\\'), null)
})

test('searches filenames in a selected profile folder without reading file contents', async () => {
  const profile = await mkdtemp(path.join(os.tmpdir(), 'aura-user-files-'))
  try {
    const documents = path.join(profile, 'Documents')
    await mkdir(path.join(documents, 'invoices'), { recursive: true })
    await writeFile(path.join(documents, 'invoices', 'May invoice.txt'), 'PRIVATE BODY THAT MUST NOT BE RETURNED')
    await writeFile(path.join(documents, 'notes.txt'), 'unrelated')

    const result = await searchUserFiles('documents', 'invoice', profile)
    assert.deepEqual(result.files, [{ folder: 'documents', name: 'May invoice.txt', relativePath: path.join('invoices', 'May invoice.txt') }])
    assert.deepEqual(result.foldersChecked, ['documents'])
    assert.equal(result.truncated, false)
  } finally {
    await rm(profile, { recursive: true, force: true })
  }
})

test('rejects empty searches and paths that escape the selected folder', async () => {
  const profile = await mkdtemp(path.join(os.tmpdir(), 'aura-user-files-'))
  try {
    await assert.rejects(() => searchUserFiles('documents', '  ', profile), /Enter a file name/)
    assert.throws(() => resolveUserRelativePath(profile, 'documents', '..\\outside.txt'), /outside the selected user folder/)
    assert.equal(isPathWithinRoot(profile, path.resolve(profile, '..', 'outside.txt')), false)
  } finally {
    await rm(profile, { recursive: true, force: true })
  }
})
