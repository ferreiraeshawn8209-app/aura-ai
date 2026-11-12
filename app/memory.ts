export type SavedMemory = {
  id: string
  text: string
  updatedAt: number
}

export type MemoryCandidate = { text: string; explicit: boolean } | null

const MAX_MEMORY_ITEMS = 80
const MAX_MEMORY_LENGTH = 400
const SENSITIVE_VALUE = /\b(?:api[\s_-]*key|password|passcode|secret|access[\s_-]*token|refresh[\s_-]*token|credential|private[\s_-]*key|bearer)\b|\bsk-[a-z0-9_-]{12,}\b/i
const STOP_WORDS = new Set(['about', 'after', 'again', 'also', 'aura', 'because', 'could', 'does', 'from', 'have', 'help', 'here', 'into', 'just', 'make', 'more', 'must', 'please', 'that', 'them', 'then', 'there', 'this', 'what', 'when', 'where', 'which', 'with', 'would', 'your'])

export function extractMemoryCandidate(input: string): MemoryCandidate {
  const text = input.trim().replace(/[.!?]+$/, '').trim()
  if (!text || SENSITIVE_VALUE.test(text)) return null

  const explicit = /^(?:please\s+)?(?:remember|save|note)(?:\s+(?:that|this))?\s+(.+)$/i.exec(text)
  if (explicit?.[1]?.trim() && explicit[1].trim().length <= MAX_MEMORY_LENGTH) {
    return { text: explicit[1].trim(), explicit: true }
  }

  if (text.length > MAX_MEMORY_LENGTH) return null
  if (/^(?:i\s+(?:prefer|like|use|work with)|my\s+(?:business|company|website|project|wake phrase|preferred voice)\s+(?:is|uses|is called))\b/i.test(text)) {
    return { text, explicit: false }
  }
  return null
}

export function parseSavedMemories(value: unknown): SavedMemory[] {
  if (!Array.isArray(value)) return []
  const result: SavedMemory[] = []
  for (const item of value) {
    if (!item || typeof item !== 'object') continue
    const memory = item as Partial<SavedMemory>
    if (typeof memory.id !== 'string' || typeof memory.text !== 'string') continue
    const text = memory.text.trim()
    if (!text || text.length > MAX_MEMORY_LENGTH || SENSITIVE_VALUE.test(text)) continue
    result.push({
      id: memory.id.slice(0, 100),
      text,
      updatedAt: typeof memory.updatedAt === 'number' && Number.isFinite(memory.updatedAt) ? memory.updatedAt : 0,
    })
  }
  return result.sort((left, right) => right.updatedAt - left.updatedAt).slice(0, MAX_MEMORY_ITEMS)
}

export function upsertMemory(memories: SavedMemory[], candidate: string, now = Date.now()): SavedMemory[] {
  const text = candidate.trim().slice(0, MAX_MEMORY_LENGTH)
  if (!text || SENSITIVE_VALUE.test(text)) return memories
  const existing = memories.find((memory) => memory.text.toLocaleLowerCase() === text.toLocaleLowerCase())
  const id = existing?.id ?? globalThis.crypto?.randomUUID?.() ?? `memory-${now}-${Math.random().toString(36).slice(2, 9)}`
  return parseSavedMemories([
    { id, text: existing?.text ?? text, updatedAt: now },
    ...memories.filter((memory) => memory.id !== existing?.id),
  ])
}

function memoryTerms(text: string): Set<string> {
  return new Set((text.toLocaleLowerCase().match(/[\p{L}\p{N}]{4,}/gu) ?? []).filter((term) => !STOP_WORDS.has(term)))
}

export function relevantMemories(query: string, memories: SavedMemory[], limit = 8): SavedMemory[] {
  const terms = memoryTerms(query)
  if (!terms.size) return []
  return memories
    .map((memory) => ({ memory, score: [...memoryTerms(memory.text)].filter((term) => terms.has(term)).length }))
    .filter((item) => item.score > 0)
    .sort((left, right) => right.score - left.score || right.memory.updatedAt - left.memory.updatedAt)
    .slice(0, Math.max(0, Math.min(limit, 8)))
    .map((item) => item.memory)
}
