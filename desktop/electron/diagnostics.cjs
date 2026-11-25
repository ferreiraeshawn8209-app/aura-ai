'use strict'

const fs = require('node:fs')
const os = require('node:os')
const path = require('node:path')
const { ensureDir } = require('./atomic.cjs')

const MAX_ENTRIES = 500
const MAX_LOG_BYTES = 2 * 1024 * 1024

/**
 * Patterns that must never reach a log file. The list mirrors the kinds of credentials this app can
 * hold: hosted AI keys, GitHub tokens, ElevenLabs keys and bearer headers.
 */
const SECRET_PATTERNS = Object.freeze([
  /\b(?:sk|rk)-(?:proj-|live-|test-)?[A-Za-z0-9_-]{16,}\b/g,
  /\bgh[pousr]_[A-Za-z0-9_]{20,}\b/g,
  /\bgithub_pat_[A-Za-z0-9_]{20,}\b/g,
  /\bxi-api-key["'\s:=]+[A-Za-z0-9_-]{8,}/gi,
  /\bBearer\s+[A-Za-z0-9._~+/=-]{8,}/gi,
  /\b(?:api[_-]?key|token|password|secret)["'\s:=]+([A-Za-z0-9._~+/=-]{12,})/gi,
])

function redact(value) {
  let text = typeof value === 'string' ? value : String(value ?? '')
  for (const pattern of SECRET_PATTERNS) {
    text = text.replace(pattern, (match) => {
      const separator = match.match(/^(.*?)(["'\s:=]+)/)
      return separator ? `${separator[1]}${separator[2]}[redacted]` : '[redacted]'
    })
  }
  return text
}

function formatDetail(detail) {
  if (detail === undefined || detail === null) return ''
  if (typeof detail === 'string') return redact(detail)
  try {
    return redact(JSON.stringify(detail))
  } catch {
    return '[unprintable detail]'
  }
}

/** Ring buffer plus a rotated text log. Every entry is redacted before it is stored anywhere. */
class Diagnostics {
  constructor({ logDir, now = () => Date.now(), fsModule = fs } = {}) {
    this.logDir = logDir
    this.now = now
    this.fsModule = fsModule
    this.entries = []
    this.logPath = path.join(logDir, 'aura-desktop.log')
  }

  record(level, message, detail) {
    const entry = {
      at: this.now(),
      level,
      message: redact(message),
      detail: formatDetail(detail),
    }
    this.entries.push(entry)
    if (this.entries.length > MAX_ENTRIES) this.entries.splice(0, this.entries.length - MAX_ENTRIES)
    this.appendToFile(entry)
    return entry
  }

  info(message, detail) {
    return this.record('info', message, detail)
  }

  warn(message, detail) {
    return this.record('warn', message, detail)
  }

  error(message, detail) {
    return this.record('error', message, detail)
  }

  appendToFile(entry) {
    if (!this.logDir) return
    try {
      ensureDir(this.logDir, this.fsModule)
      this.rotateIfNeeded()
      const line = `${new Date(entry.at).toISOString()} ${entry.level.toUpperCase()} ${entry.message}${
        entry.detail ? ` ${entry.detail}` : ''
      }\n`
      this.fsModule.appendFileSync(this.logPath, line, 'utf8')
    } catch {
      // Logging must never take the app down.
    }
  }

  rotateIfNeeded() {
    try {
      const stat = this.fsModule.statSync(this.logPath)
      if (stat.size < MAX_LOG_BYTES) return
      this.fsModule.renameSync(this.logPath, `${this.logPath}.1`)
    } catch {
      // No file yet.
    }
  }

  recent(limit = 100) {
    return this.entries.slice(-Math.max(1, Math.min(limit, MAX_ENTRIES)))
  }

  exportText() {
    return this.entries
      .map((entry) => `${new Date(entry.at).toISOString()} ${entry.level.toUpperCase()} ${entry.message} ${entry.detail}`.trim())
      .join('\n')
  }

  readLogFile(limit = 400) {
    try {
      const text = this.fsModule.readFileSync(this.logPath, 'utf8')
      return text.split(/\r?\n/).filter(Boolean).slice(-limit)
    } catch {
      return []
    }
  }
}

function bytesToGb(bytes) {
  return Math.round((bytes / 1024 / 1024 / 1024) * 10) / 10
}

/** A snapshot for the Dashboard and Diagnostics screens. Contains no personal file contents. */
function systemInfo({ appVersion, electronVersion, nodeVersion, chromeVersion, dataDir, platform = process.platform } = {}) {
  const cpus = os.cpus()
  return {
    appVersion: appVersion ?? '0.0.0',
    platform,
    arch: os.arch(),
    osRelease: os.release(),
    hostname: os.hostname(),
    cpuModel: cpus[0]?.model?.trim() ?? 'Unknown CPU',
    cpuCount: cpus.length,
    totalMemoryGb: bytesToGb(os.totalmem()),
    freeMemoryGb: bytesToGb(os.freemem()),
    uptimeHours: Math.round((os.uptime() / 3600) * 10) / 10,
    electronVersion: electronVersion ?? '',
    nodeVersion: nodeVersion ?? process.versions.node,
    chromeVersion: chromeVersion ?? '',
    dataDir: dataDir ?? '',
  }
}

/** Sample CPU utilisation over a short window; `os.loadavg` is meaningless on Windows. */
async function cpuPercent(sampleMs = 250) {
  const start = os.cpus()
  await new Promise((resolve) => setTimeout(resolve, sampleMs))
  const end = os.cpus()
  let idle = 0
  let total = 0
  for (let index = 0; index < start.length; index += 1) {
    const before = start[index].times
    const after = end[index].times
    const beforeTotal = before.user + before.nice + before.sys + before.idle + before.irq
    const afterTotal = after.user + after.nice + after.sys + after.idle + after.irq
    idle += after.idle - before.idle
    total += afterTotal - beforeTotal
  }
  if (total <= 0) return 0
  return Math.max(0, Math.min(100, Math.round((1 - idle / total) * 100)))
}

module.exports = { Diagnostics, redact, systemInfo, cpuPercent, SECRET_PATTERNS }
