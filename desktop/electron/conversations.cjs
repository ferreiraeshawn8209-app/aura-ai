'use strict'

const crypto = require('node:crypto')
const fs = require('node:fs')
const path = require('node:path')
const { ensureDir, readJson, writeJsonAtomic } = require('./atomic.cjs')

const ID_PATTERN = /^[a-z0-9-]{8,64}$/i
const MAX_MESSAGES = 400
const MAX_CONTENT = 120_000
const MAX_TITLE = 80

function titleFrom(text) {
  const clean = String(text ?? '').replace(/\s+/g, ' ').trim()
  if (!clean) return 'New conversation'
  return clean.length > 64 ? `${clean.slice(0, 61)}…` : clean
}

/**
 * One JSON file per conversation under the app's private data directory.
 *
 * Writes are atomic, ids are validated before they touch the filesystem (no path traversal), and a
 * corrupt file is skipped rather than breaking the whole history.
 */
class ConversationStore {
  constructor({ dir, fsModule = fs, now = () => Date.now(), idFactory = () => crypto.randomUUID() } = {}) {
    this.dir = dir
    this.fsModule = fsModule
    this.now = now
    this.idFactory = idFactory
    ensureDir(dir, this.fsModule)
  }

  fileFor(id) {
    if (!ID_PATTERN.test(String(id ?? ''))) throw new Error('That conversation id is not valid.')
    return path.join(this.dir, `${id}.json`)
  }

  load(id) {
    const value = readJson(this.fileFor(id), null, this.fsModule)
    if (!value || typeof value !== 'object' || !Array.isArray(value.messages)) {
      throw new Error('That conversation could not be read.')
    }
    return value
  }

  save(conversation) {
    writeJsonAtomic(this.fileFor(conversation.id), conversation, this.fsModule)
    return conversation
  }

  create(title = 'New conversation') {
    const at = this.now()
    const conversation = {
      id: this.idFactory(),
      title: titleFrom(title),
      createdAt: at,
      updatedAt: at,
      messages: [],
    }
    return this.save(conversation)
  }

  get(id) {
    return this.load(id)
  }

  list() {
    let names = []
    try {
      names = this.fsModule.readdirSync(this.dir).filter((name) => name.endsWith('.json'))
    } catch {
      return []
    }
    const summaries = []
    for (const name of names) {
      const id = name.replace(/\.json$/, '')
      if (!ID_PATTERN.test(id)) continue
      const conversation = readJson(path.join(this.dir, name), null, this.fsModule)
      if (!conversation || !Array.isArray(conversation.messages)) continue
      const last = conversation.messages[conversation.messages.length - 1]
      summaries.push({
        id: conversation.id ?? id,
        title: conversation.title ?? 'Conversation',
        createdAt: conversation.createdAt ?? 0,
        updatedAt: conversation.updatedAt ?? 0,
        messageCount: conversation.messages.length,
        preview: typeof last?.content === 'string' ? last.content.slice(0, 140) : '',
      })
    }
    return summaries.sort((left, right) => right.updatedAt - left.updatedAt)
  }

  append(id, message) {
    const conversation = this.load(id)
    const role = message?.role
    if (!['user', 'assistant', 'system'].includes(role)) throw new Error('That message role is not valid.')
    if (typeof message.content !== 'string' || !message.content.trim()) throw new Error('The message is empty.')
    if (message.content.length > MAX_CONTENT) throw new Error('That message is too long to store.')
    if (conversation.messages.length >= MAX_MESSAGES) {
      throw new Error('This conversation is full. Start a new one to keep the history readable.')
    }
    const entry = {
      role,
      content: message.content.slice(0, MAX_CONTENT),
      at: this.now(),
      ...(message.provider ? { provider: String(message.provider).slice(0, 40) } : {}),
      ...(message.model ? { model: String(message.model).slice(0, 180) } : {}),
      ...(message.latencyMs ? { latencyMs: Number(message.latencyMs) || 0 } : {}),
    }
    conversation.messages.push(entry)
    conversation.updatedAt = entry.at
    if (role === 'user' && (conversation.title === 'New conversation' || !conversation.title)) {
      conversation.title = titleFrom(entry.content)
    }
    return this.save(conversation)
  }

  rename(id, title) {
    const conversation = this.load(id)
    conversation.title = titleFrom(title).slice(0, MAX_TITLE)
    conversation.updatedAt = this.now()
    return this.save(conversation)
  }

  remove(id) {
    this.fsModule.unlinkSync(this.fileFor(id))
    return { id, removed: true }
  }

  search(query) {
    const needle = String(query ?? '').trim().toLowerCase()
    if (!needle) return this.list()
    return this.list().filter((summary) => {
      if (summary.title.toLowerCase().includes(needle)) return true
      try {
        return this.load(summary.id).messages.some((message) =>
          String(message.content ?? '').toLowerCase().includes(needle),
        )
      } catch {
        return false
      }
    })
  }
}

module.exports = { ConversationStore, titleFrom, ID_PATTERN }
