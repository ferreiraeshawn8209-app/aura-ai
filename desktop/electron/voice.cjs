'use strict'

const { spawn } = require('node:child_process')
const readline = require('node:readline')

/**
 * Bridge to the Windows speech recognizer.
 *
 * Chromium's Web Speech API needs a cloud service and is not dependable inside Electron, so
 * recognition uses Windows' own offline engine (System.Speech) through a small PowerShell helper.
 * The helper prints one JSON object per line; this class turns that into events and never lets a
 * stray console line break the app.
 */
class SpeechBridge {
  constructor({ scriptPath, powershell = 'powershell.exe', spawnImpl = spawn, logger = null, onExit = null } = {}) {
    this.scriptPath = scriptPath
    this.powershell = powershell
    this.spawnImpl = spawnImpl
    this.logger = logger
    this.onExit = onExit
    this.child = null
    this.stderr = ''
  }

  get running() {
    return Boolean(this.child && !this.child.killed)
  }

  runProbe({ culture = 'en-US', timeoutMs = 15_000 } = {}) {
    return new Promise((resolve) => {
      let output = ''
      let settled = false
      const finish = (value) => {
        if (settled) return
        settled = true
        resolve(value)
      }
      let child
      try {
        child = this.spawnImpl(
          this.powershell,
          ['-NoProfile', '-NonInteractive', '-ExecutionPolicy', 'Bypass', '-File', this.scriptPath, '-Probe', '-Culture', culture],
          { windowsHide: true, stdio: ['ignore', 'pipe', 'pipe'] },
        )
      } catch (error) {
        finish({ ok: false, recognizers: [], error: `The speech helper could not start: ${error.message}` })
        return
      }
      const timer = setTimeout(() => {
        try {
          child.kill()
        } catch {
          /* already gone */
        }
        finish({ ok: false, recognizers: [], error: 'The speech helper did not answer in time.' })
      }, timeoutMs)
      child.stdout.on('data', (chunk) => {
        output += chunk.toString('utf8')
      })
      child.on('error', (error) => {
        clearTimeout(timer)
        finish({ ok: false, recognizers: [], error: `The speech helper could not start: ${error.message}` })
      })
      child.on('close', () => {
        clearTimeout(timer)
        const line = output.split(/\r?\n/).map((value) => value.trim()).filter(Boolean).pop()
        if (!line) {
          finish({ ok: false, recognizers: [], error: 'The speech helper returned no recognizer information.' })
          return
        }
        try {
          const parsed = JSON.parse(line)
          finish({
            ok: Boolean(parsed.ok),
            recognizers: Array.isArray(parsed.recognizers) ? parsed.recognizers : [],
            error: typeof parsed.error === 'string' ? parsed.error : '',
          })
        } catch {
          finish({ ok: false, recognizers: [], error: 'The speech helper returned an unreadable answer.' })
        }
      })
    })
  }

  start({ culture = 'en-US', onEvent = () => {} } = {}) {
    if (this.running) return { started: true }
    this.stderr = ''
    let child
    try {
      child = this.spawnImpl(
        this.powershell,
        ['-NoProfile', '-NonInteractive', '-ExecutionPolicy', 'Bypass', '-File', this.scriptPath, '-Culture', culture],
        { windowsHide: true, stdio: ['ignore', 'pipe', 'pipe'] },
      )
    } catch (error) {
      onEvent({ type: 'error', message: `The speech helper could not start: ${error.message}` })
      return { started: false, error: error.message }
    }
    this.child = child

    const lines = readline.createInterface({ input: child.stdout })
    lines.on('line', (line) => {
      const text = line.trim()
      if (!text) return
      try {
        const payload = JSON.parse(text)
        onEvent(payload)
      } catch {
        this.logger?.warn('The speech helper printed an unreadable line.', { line: text.slice(0, 200) })
      }
    })

    child.stderr.on('data', (chunk) => {
      const text = chunk.toString('utf8').trim()
      if (!text) return
      this.stderr = `${this.stderr}${text}\n`.slice(-2000)
      this.logger?.warn('Speech helper diagnostic output.', { line: text.slice(0, 400) })
    })

    child.on('error', (error) => {
      onEvent({ type: 'error', message: `The speech helper could not start: ${error.message}` })
    })

    child.on('close', (code) => {
      const wasRunning = this.child === child
      if (wasRunning) this.child = null
      if (wasRunning) {
        onEvent({ type: 'stopped', code })
        this.onExit?.()
      }
    })

    return { started: true }
  }

  stop() {
    const child = this.child
    this.child = null
    if (!child) return { stopped: false }
    try {
      child.kill()
    } catch {
      /* already gone */
    }
    return { stopped: true }
  }
}

module.exports = { SpeechBridge }
