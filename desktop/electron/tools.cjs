'use strict'

const fs = require('node:fs')
const path = require('node:path')
const { readJson, writeJsonAtomic, ensureDir } = require('./atomic.cjs')

const RISK = Object.freeze({
  LOW: 'low',
  CONFIRM: 'confirm',
  DESTRUCTIVE: 'destructive',
  FINANCIAL: 'financial',
  EXTERNAL: 'external',
})

/**
 * Everything except a read-only local tool needs the owner's explicit approval. Financial and
 * external-communication tools are never auto-approved, even if a future caller asks for it.
 */
function requiresConfirmation(risk) {
  return risk !== RISK.LOW
}

class ConfirmationRequired extends Error {
  constructor(tool, message) {
    super(message ?? `"${tool.name}" needs your approval before it runs.`)
    this.name = 'ConfirmationRequired'
    this.confirmationRequired = true
    this.toolId = tool.id
    this.risk = tool.risk
  }
}

/**
 * A small, explicit tool registry. The permission policy is the important part: the UI must show
 * what will happen, and consequential actions cannot run without `confirmed: true` from the owner.
 */
class ToolRegistry {
  constructor({ dataDir, now = () => Date.now(), systemInfo, fsModule = fs } = {}) {
    this.dataDir = dataDir
    this.now = now
    this.systemInfo = systemInfo
    this.fsModule = fsModule
    this.tools = new Map()
    this.registerDefaults()
  }

  register(tool) {
    if (!tool?.id || !tool?.name || !Object.values(RISK).includes(tool.risk)) {
      throw new Error('A tool needs an id, a name and a valid risk level.')
    }
    this.tools.set(tool.id, {
      enabled: true,
      description: '',
      ...tool,
      requiresConfirmation: requiresConfirmation(tool.risk),
    })
    return this.tools.get(tool.id)
  }

  registerDefaults() {
    this.register({
      id: 'clock.now',
      name: 'Current date and time',
      description: 'Reads the PC clock. Read-only and local.',
      risk: RISK.LOW,
      run: () => {
        const at = new Date(this.now())
        return { iso: at.toISOString(), local: at.toLocaleString() }
      },
    })

    this.register({
      id: 'system.status',
      name: 'System status',
      description: 'Reports CPU, memory and uptime for this PC. Read-only and local.',
      risk: RISK.LOW,
      run: () => (typeof this.systemInfo === 'function' ? this.systemInfo() : {}),
    })

    this.register({
      id: 'notes.save',
      name: 'Save a note',
      description: 'Writes a note into Aura\'s own data folder. Nothing else on the PC is touched.',
      risk: RISK.CONFIRM,
      params: [{ name: 'text', required: true, maxLength: 2000 }],
      run: ({ text }) => {
        const value = String(text ?? '').trim()
        if (!value) throw new Error('Write the note text first.')
        if (value.length > 2000) throw new Error('That note is too long.')
        const file = path.join(this.dataDir, 'notes.json')
        const notes = readJson(file, [], this.fsModule)
        const note = { id: `${this.now()}-${Math.random().toString(36).slice(2, 8)}`, text: value, at: this.now() }
        notes.unshift(note)
        ensureDir(this.dataDir, this.fsModule)
        writeJsonAtomic(file, notes.slice(0, 200), this.fsModule)
        return { saved: true, id: note.id }
      },
    })

    this.register({
      id: 'notes.delete',
      name: 'Delete a saved note',
      description: 'Permanently removes one of Aura\'s own notes. This cannot be undone.',
      risk: RISK.DESTRUCTIVE,
      params: [{ name: 'id', required: true }],
      run: ({ id }) => {
        const file = path.join(this.dataDir, 'notes.json')
        const notes = readJson(file, [], this.fsModule)
        const next = notes.filter((note) => note.id !== id)
        if (next.length === notes.length) throw new Error('That note no longer exists.')
        writeJsonAtomic(file, next, this.fsModule)
        return { removed: true, id }
      },
    })
  }

  list() {
    return [...this.tools.values()]
      .filter((tool) => tool.enabled)
      .map((tool) => ({
        id: tool.id,
        name: tool.name,
        description: tool.description,
        risk: tool.risk,
        requiresConfirmation: tool.requiresConfirmation,
        params: tool.params ?? [],
      }))
  }

  get(id) {
    const tool = this.tools.get(id)
    if (!tool || !tool.enabled) throw new Error('That tool is not available.')
    return tool
  }

  /**
   * Runs a tool only when the permission policy allows it.
   *
   * @param {{confirmed?: boolean}} approval set by the owner's confirmation dialog
   */
  async run(id, args = {}, approval = {}) {
    const tool = this.get(id)
    if (tool.requiresConfirmation && approval.confirmed !== true) throw new ConfirmationRequired(tool)
    const result = await tool.run(args)
    return { tool: tool.id, risk: tool.risk, result }
  }
}

module.exports = { ToolRegistry, ConfirmationRequired, RISK, requiresConfirmation }
