'use strict'

const assert = require('node:assert/strict')
const fs = require('node:fs')
const os = require('node:os')
const path = require('node:path')
const test = require('node:test')
const { Diagnostics, redact, systemInfo } = require('../electron/diagnostics.cjs')

test('API keys, tokens and bearer headers are redacted', () => {
  const key = 'sk-or-v1-0123456789abcdef0123456789abcdef'
  assert.equal(redact(`Key is ${key}`), 'Key is [redacted]')
  assert.equal(redact('ghp_abcdefghijklmnopqrstuvwxyz012345').includes('ghp_'), false)
  assert.equal(redact('Authorization: Bearer abcdefghijklmnop').includes('abcdefghijklmnop'), false)
  assert.equal(redact('api_key = "abcdefghijklmnopqrst"').includes('abcdefghijklmnopqrst'), false)
  assert.equal(redact('password: hunterhunterhunter').includes('hunterhunterhunter'), false)
  assert.equal(redact('nothing secret here'), 'nothing secret here')
})

test('a log entry is redacted before it is stored or written', () => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'aura-logs-'))
  try {
    const diagnostics = new Diagnostics({ logDir: dir })
    diagnostics.info('Saving key sk-or-v1-0123456789abcdef0123456789abcdef', { token: 'ghp_abcdefghijklmnopqrstuvwxyz012345' })
    const entry = diagnostics.recent(1)[0]
    assert.equal(entry.message.includes('sk-or-v1'), false)
    assert.equal(entry.detail.includes('ghp_'), false)

    const file = fs.readFileSync(diagnostics.logPath, 'utf8')
    assert.equal(file.includes('sk-or-v1'), false)
    assert.equal(file.includes('ghp_'), false)
    assert.match(file, /\[redacted\]/)
  } finally {
    fs.rmSync(dir, { recursive: true, force: true })
  }
})

test('the ring buffer keeps the newest entries and stays bounded', () => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'aura-logs-ring-'))
  try {
    const diagnostics = new Diagnostics({ logDir: dir, now: () => 1 })
    for (let index = 0; index < 620; index += 1) diagnostics.info(`entry ${index}`)
    const recent = diagnostics.recent(500)
    assert.equal(recent.length, 500)
    assert.equal(recent[recent.length - 1].message, 'entry 619')
  } finally {
    fs.rmSync(dir, { recursive: true, force: true })
  }
})

test('system information reports the real machine without personal files', () => {
  const info = systemInfo({ appVersion: '1.0.0', dataDir: 'C:/data' })
  assert.equal(info.appVersion, '1.0.0')
  assert.equal(info.dataDir, 'C:/data')
  assert.ok(info.cpuCount > 0)
  assert.ok(info.totalMemoryGb > 0)
  assert.ok(typeof info.osRelease === 'string')
  assert.equal(Object.keys(info).some((key) => /document|file|path/i.test(key)), false)
})
