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

const MAX_PARAM_LENGTH = 4000

/**
 * Everything except a read-only local tool needs the owner's explicit approval. Financial and
 * external-communication tools are never auto-approved, even if a future caller asks for it.
 */
function requiresConfirmation(risk) {
  return risk !== RISK.LOW
}

class ToolArgumentError extends Error {
  constructor(message) {
    super(message)
    this.name = 'ToolArgumentError'
  }
}

/**
 * Provider function names may only use letters, digits, `_` and `-`, so `notes.save` becomes
 * `notes_save`. The registry maps the provider name back to its own id.
 */
function definitionName(id) {
  return String(id ?? '').replace(/[^A-Za-z0-9_-]/g, '_').slice(0, 64)
}

/** Builds the JSON schema the model is shown for one tool's declared parameters. */
function schemaFor(tool) {
  const params = tool.params ?? []
  const properties = {}
  for (const param of params) {
    properties[param.name] = {
      type: 'string',
      description: param.description ?? `Value for ${param.name}.`,
      ...(param.maxLength ? { maxLength: param.maxLength } : {}),
    }
  }
  return {
    type: 'object',
    properties,
    required: params.filter((param) => param.required).map((param) => param.name),
    additionalProperties: false,
  }
}

/**
 * Coerces model-supplied arguments to the declared parameter list.
 *
 * Model output is untrusted: unknown keys are dropped, values are forced to strings, and every
 * string is clamped, so a tool never receives a shape it did not declare.
 */
function sanitizeArgs(tool, args) {
  if (args === undefined || args === null) args = {}
  if (typeof args !== 'object' || Array.isArray(args)) {
    throw new ToolArgumentError('Tool arguments must be an object.')
  }
  const params = tool.params ?? []
  const safe = {}
  for (const param of params) {
    const raw = args[param.name]
    if (raw === undefined || raw === null) {
      if (param.required) throw new ToolArgumentError(`"${param.name}" is required for ${tool.name}.`)
      continue
    }
    let value
    if (typeof raw === 'string') value = raw.trim()
    else if (typeof raw === 'number' || typeof raw === 'boolean') value = String(raw)
    else value = JSON.stringify(raw)
    const limit = Math.min(Number(param.maxLength) || MAX_PARAM_LENGTH, MAX_PARAM_LENGTH)
    safe[param.name] = value.slice(0, limit)
  }
  return safe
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
    const callName = definitionName(tool.id)
    for (const existing of this.tools.values()) {
      if (existing.id !== tool.id && definitionName(existing.id) === callName) {
        throw new Error('Another tool already uses that function name.')
      }
    }
    this.tools.set(tool.id, {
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
    return [...this.tools.values()].map((tool) => ({
      id: tool.id,
      callName: definitionName(tool.id),
      name: tool.name,
      description: tool.description,
      risk: tool.risk,
      requiresConfirmation: tool.requiresConfirmation,
      params: tool.params ?? [],
    }))
  }

  /** The tool definitions a chat request offers to the model, in provider-neutral form. */
  definitions() {
    return [...this.tools.values()].map((tool) => ({
      type: 'function',
      function: {
        name: definitionName(tool.id),
        description: `${tool.name}. ${tool.description}`.trim(),
        parameters: schemaFor(tool),
      },
    }))
  }

  /** Finds a tool from the function name a model asked for, or returns null. */
  resolve(name) {
    const wanted = String(name ?? '').trim()
    if (!wanted) return null
    for (const tool of this.tools.values()) {
      if (tool.id === wanted || definitionName(tool.id) === wanted) return tool
    }
    return null
  }

  get(id) {
    const tool = this.tools.get(id)
    if (!tool) throw new Error('That tool is not available.')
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
    const result = await tool.run(sanitizeArgs(tool, args))
    return { tool: tool.id, risk: tool.risk, result }
  }
}

module.exports = {
  ToolRegistry,
  ConfirmationRequired,
  ToolArgumentError,
  RISK,
  requiresConfirmation,
  definitionName,
  schemaFor,
  sanitizeArgs,
}
