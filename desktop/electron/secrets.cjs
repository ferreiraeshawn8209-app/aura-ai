'use strict'

const fs = require('node:fs')
const path = require('node:path')
const { ensureDir } = require('./atomic.cjs')

const NAME_PATTERN = /^[A-Za-z0-9_.-]{1,64}$/
const MAX_VALUE_LENGTH = 8192

/**
 * Credential vault backed by the operating system's encryption.
 *
 * On Windows `safeStorage` uses DPAPI, so the file is readable only by this Windows account on this
 * machine. Values are encrypted as one blob and are never written in plain text; if the platform
 * cannot encrypt, saving is refused instead of silently falling back to a plain file. The renderer
 * never receives a value — only the fact that a key is stored.
 */
class SecretVault {
  constructor({ filePath, safeStorage, fsModule = fs, logger = null }) {
    this.filePath = filePath
    this.safeStorage = safeStorage
    this.fsModule = fsModule
    this.logger = logger
    this.cache = null
  }

  available() {
    try {
      return Boolean(this.safeStorage && this.safeStorage.isEncryptionAvailable())
    } catch {
      return false
    }
  }

  requireAvailable() {
    if (!this.available()) {
      throw new Error(
        'Windows credential encryption is unavailable, so Aura will not store a key. ' +
          'Sign in to Windows with a normal user profile and try again.',
      )
    }
  }

  readAll() {
    if (this.cache) return this.cache
    this.cache = {}
    try {
      if (!this.fsModule.existsSync(this.filePath)) return this.cache
      const encoded = this.fsModule.readFileSync(this.filePath, 'utf8').trim()
      if (!encoded) return this.cache
      const json = this.safeStorage.decryptString(Buffer.from(encoded, 'base64'))
      const parsed = JSON.parse(json)
      if (parsed && typeof parsed === 'object' && !Array.isArray(parsed)) {
        for (const [name, value] of Object.entries(parsed)) {
          if (NAME_PATTERN.test(name) && typeof value === 'string') this.cache[name] = value
        }
      }
    } catch (error) {
      this.logger?.warn('The saved credentials could not be decrypted; they were not used.', {
        reason: error?.message ?? 'unknown',
      })
      this.cache = {}
    }
    return this.cache
  }

  writeAll(values) {
    this.requireAvailable()
    ensureDir(path.dirname(this.filePath), this.fsModule)
    const payload = Buffer.from(JSON.stringify(values), 'utf8')
    const encrypted = this.safeStorage.encryptString(payload.toString('utf8'))
    this.fsModule.writeFileSync(this.filePath, Buffer.from(encrypted).toString('base64'), {
      encoding: 'utf8',
      mode: 0o600,
    })
    this.cache = values
  }

  get(name) {
    if (!NAME_PATTERN.test(name)) return ''
    return this.readAll()[name] ?? ''
  }

  has(name) {
    return Boolean(this.get(name))
  }

  set(name, value) {
    if (!NAME_PATTERN.test(name)) throw new Error('That credential name is not valid.')
    if (typeof value !== 'string' || !value.trim()) throw new Error('Enter a value before saving.')
    if (value.length > MAX_VALUE_LENGTH) throw new Error('That credential is too long.')
    const next = { ...this.readAll(), [name]: value.trim() }
    this.writeAll(next)
    return { name, stored: true }
  }

  remove(name) {
    if (!NAME_PATTERN.test(name)) return { name, removed: false }
    const current = this.readAll()
    if (!(name in current)) return { name, removed: false }
    const next = { ...current }
    delete next[name]
    this.writeAll(next)
    return { name, removed: true }
  }

  /** Names only: the renderer must never see a secret value. */
  names() {
    return Object.keys(this.readAll()).sort()
  }

  status(name) {
    return { name, configured: this.has(name) }
  }
}

module.exports = { SecretVault, NAME_PATTERN }
