'use strict'

const assert = require('node:assert/strict')
const fs = require('node:fs')
const os = require('node:os')
const path = require('node:path')
const test = require('node:test')
const { SecretVault } = require('../electron/secrets.cjs')

/** Stand-in for DPAPI: the vault must call it, and the file must not hold the raw value. */
const fakeSafeStorage = {
  available: true,
  isEncryptionAvailable() {
    return this.available
  },
  encryptString(value) {
    return Buffer.from(`enc:${Buffer.from(value, 'utf8').toString('base64')}`, 'utf8')
  },
  decryptString(buffer) {
    const text = buffer.toString('utf8')
    assert.ok(text.startsWith('enc:'), 'the vault must store encrypted bytes')
    return Buffer.from(text.slice(4), 'base64').toString('utf8')
  },
}

function withVault(run) {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'aura-secrets-'))
  try {
    const vault = new SecretVault({ filePath: path.join(dir, 'secrets.bin'), safeStorage: fakeSafeStorage })
    return run(vault, dir)
  } finally {
    fs.rmSync(dir, { recursive: true, force: true })
  }
}

test('a saved key round-trips and is never written in plain text', () => {
  withVault((vault, dir) => {
    const secret = 'sk-or-v1-abcdefghijklmnopqrstuvwxyz012345'
    vault.set('openrouter.apiKey', secret)
    assert.equal(vault.get('openrouter.apiKey'), secret)
    assert.equal(vault.has('openrouter.apiKey'), true)

    const raw = fs.readFileSync(path.join(dir, 'secrets.bin'), 'utf8')
    assert.equal(raw.includes(secret), false, 'the plaintext key must not appear on disk')
    assert.equal(raw.includes('openrouter.apiKey'), false, 'even the name is encrypted')
  })
})

test('values survive a restart and names are listed without values', () => {
  withVault((vault, dir) => {
    vault.set('openrouter.apiKey', 'key-one')
    vault.set('elevenlabs.apiKey', 'key-two')
    const reopened = new SecretVault({ filePath: path.join(dir, 'secrets.bin'), safeStorage: fakeSafeStorage })
    assert.equal(reopened.get('elevenlabs.apiKey'), 'key-two')
    assert.deepEqual(reopened.names(), ['elevenlabs.apiKey', 'openrouter.apiKey'])
    assert.deepEqual(reopened.status('openrouter.apiKey'), { name: 'openrouter.apiKey', configured: true })
  })
})

test('removing a key deletes it from disk', () => {
  withVault((vault, dir) => {
    vault.set('openrouter.apiKey', 'key-one')
    assert.deepEqual(vault.remove('openrouter.apiKey'), { name: 'openrouter.apiKey', removed: true })
    assert.equal(vault.has('openrouter.apiKey'), false)
    const reopened = new SecretVault({ filePath: path.join(dir, 'secrets.bin'), safeStorage: fakeSafeStorage })
    assert.equal(reopened.has('openrouter.apiKey'), false)
  })
})

test('an unknown or empty credential is refused', () => {
  withVault((vault) => {
    assert.throws(() => vault.set('../../etc/passwd', 'value'), /not valid/)
    assert.throws(() => vault.set('openrouter.apiKey', '   '), /Enter a value/)
    assert.equal(vault.get('../../etc/passwd'), '')
  })
})

test('when Windows encryption is unavailable the vault refuses to save', () => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'aura-secrets-off-'))
  try {
    const vault = new SecretVault({
      filePath: path.join(dir, 'secrets.bin'),
      safeStorage: { ...fakeSafeStorage, isEncryptionAvailable: () => false },
    })
    assert.equal(vault.available(), false)
    assert.throws(() => vault.set('openrouter.apiKey', 'value'), /will not store a key/)
    assert.equal(fs.existsSync(path.join(dir, 'secrets.bin')), false)
  } finally {
    fs.rmSync(dir, { recursive: true, force: true })
  }
})
