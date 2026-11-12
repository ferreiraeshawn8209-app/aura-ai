type SearchableConversation = {
  title: string
  messages: Array<{ content: string }>
}

const SMALL_NUMBERS: Record<string, number> = {
  zero: 0,
  one: 1,
  two: 2,
  three: 3,
  four: 4,
  five: 5,
  six: 6,
  seven: 7,
  eight: 8,
  nine: 9,
  ten: 10,
  eleven: 11,
  twelve: 12,
  thirteen: 13,
  fourteen: 14,
  fifteen: 15,
  sixteen: 16,
  seventeen: 17,
  eighteen: 18,
  nineteen: 19,
}

const TENS: Record<string, number> = {
  twenty: 20,
  thirty: 30,
  forty: 40,
  fifty: 50,
  sixty: 60,
  seventy: 70,
  eighty: 80,
  ninety: 90,
}

const SMALL_NUMBER_WORD = Object.keys(SMALL_NUMBERS).join('|')
const TENS_WORD = Object.keys(TENS).join('|')
const UNIT_WORD = Object.entries(SMALL_NUMBERS)
  .filter(([, value]) => value >= 1 && value <= 9)
  .map(([word]) => word)
  .join('|')

/** Normalize common spoken number forms so searches match speech transcripts saved as digits. */
export function normalizeConversationSearchText(value: string): string {
  const lowered = value.toLocaleLowerCase()
  const withCompoundNumbers = lowered.replace(
    new RegExp(`\\b(${TENS_WORD})(?:[\\s-]+(${UNIT_WORD}))?\\b`, 'g'),
    (phrase, tensWord: string, unitWord?: string) => String(TENS[tensWord] + (unitWord ? SMALL_NUMBERS[unitWord] : 0)),
  )

  return withCompoundNumbers
    .replace(new RegExp(`\\b(${SMALL_NUMBER_WORD})\\b`, 'g'), (word) => String(SMALL_NUMBERS[word]))
    .replace(/\s+/g, ' ')
    .trim()
}

export function conversationMatchesSearch(conversation: SearchableConversation, query: string): boolean {
  const normalizedQuery = normalizeConversationSearchText(query.trim())
  if (!normalizedQuery) return true

  return [conversation.title, ...conversation.messages.map((message) => message.content)]
    .some((text) => normalizeConversationSearchText(text).includes(normalizedQuery))
}
