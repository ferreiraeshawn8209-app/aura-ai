const WAKE_TOKEN = '(?:yo|yoh|you|yoo)'
const WAKE_PHRASE = new RegExp(`(?:\\b${WAKE_TOKEN}(?:[\\s,.:;!?-]+${WAKE_TOKEN}){2}\\b|\\byoyoyo\\b)`, 'i')
const WAKE_PARTIAL = new RegExp(`^\\s*(?:${WAKE_TOKEN}(?:[\\s,.:;!?-]+${WAKE_TOKEN}){0,2}|yoyo|yoyoyo)[\\s,.:;!?-]*$`, 'i')
const WAKE_CONTINUATION = new RegExp(`^\\s*${WAKE_TOKEN}\\b`, 'i')

function wakeWordCount(transcript: string) {
  return transcript.match(/\b(?:yo|yoh|you|yoo)\b/gi)?.length ?? (/\byoyoyo\b/i.test(transcript) ? 3 : 0)
}

/** Ignore speech-recognition text that overlaps Aura's active spoken segment. */
export function isLikelySpeechEcho(spokenText: string, transcript: string) {
  const spokenWords: string[] = spokenText.toLocaleLowerCase().match(/[\p{L}\p{N}]+/gu) ?? []
  const heardWords: string[] = transcript.toLocaleLowerCase().match(/[\p{L}\p{N}]+/gu) ?? []
  if (!spokenWords.length || !heardWords.length) return false
  if (heardWords.length === 1) return heardWords[0].length >= 2 && spokenWords.includes(heardWords[0])
  if (spokenWords.length < heardWords.length) return false

  const spoken = ` ${spokenWords.join(' ')} `
  const heard = ` ${heardWords.join(' ')} `
  return spoken.includes(heard)
}

/** Keeps a short echo window so a late browser final result cannot become a new user command. */
export class RecentSpeechEchoGuard {
  private spokenText = ''
  private expiresAt = 0

  remember(spokenText: string, now = Date.now(), windowMs = 2_000) {
    this.spokenText = spokenText.trim()
    this.expiresAt = this.spokenText ? now + Math.max(0, windowMs) : 0
  }

  isEcho(transcript: string, now = Date.now()) {
    if (!this.spokenText || now > this.expiresAt) {
      this.reset()
      return false
    }
    return isLikelySpeechEcho(this.spokenText, transcript)
  }

  reset() {
    this.spokenText = ''
    this.expiresAt = 0
  }
}

/** Requires two consistent non-echo interim transcripts before stopping TTS. */
export class BargeInPartialGuard {
  private previousPartial = ''
  private stablePartialCount = 0

  shouldPauseFor(spokenText: string, transcript: string): boolean {
    const normalized = transcript
      .toLocaleLowerCase()
      .replace(/[^\p{L}\p{N} ]+/gu, ' ')
      .trim()
      .replace(/\s+/g, ' ')

    if (!normalized || normalized.length < 2 || PARTIAL_FILLERS.has(normalized) || isLikelySpeechEcho(spokenText, normalized)) {
      this.reset()
      return false
    }

    const continuesSameUtterance = this.previousPartial !== '' &&
      (normalized.startsWith(this.previousPartial) || this.previousPartial.startsWith(normalized))
    this.stablePartialCount = continuesSameUtterance ? this.stablePartialCount + 1 : 1
    this.previousPartial = normalized
    if (this.stablePartialCount < 2) return false

    this.reset()
    return true
  }

  reset() {
    this.previousPartial = ''
    this.stablePartialCount = 0
  }
}

const PARTIAL_FILLERS = new Set(['uh', 'um', 'hmm', 'mm'])

/**
 * Browser recognizers return alternatives in confidence order. Prefer a
 * locally answerable command when present; otherwise keep the recognizer's
 * highest-ranked complete wake transcript instead of guessing by its length.
 */
export function selectWakeAlternative(
  alternatives: readonly string[],
  hasPendingWake: boolean,
  isDeterministicCommand: (command: string) => boolean = () => false,
): string | null {
  const candidates = alternatives.map((candidate) => candidate.trim()).filter(Boolean)
  const completePhrases = candidates.filter((candidate) => WAKE_PHRASE.test(candidate))
  if (completePhrases.length) {
    const deterministicCommand = completePhrases.find((candidate) => {
      const wakeMatch = candidate.match(WAKE_PHRASE)
      if (!wakeMatch) return false
      const command = candidate.slice((wakeMatch.index ?? 0) + wakeMatch[0].length)
        .replace(/^[\s,.:;!?-]+/, '')
        .trim()
      return command.length > 0 && isDeterministicCommand(command)
    })
    return deterministicCommand ?? completePhrases[0]
  }

  if (hasPendingWake) {
    const continuations = candidates.filter((candidate) => WAKE_CONTINUATION.test(candidate))
    if (continuations.length) {
      return continuations.sort((left, right) => right.length - left.length)[0]
    }
  }

  const partialPhrases = candidates.filter((candidate) => WAKE_PARTIAL.test(candidate))
  if (!partialPhrases.length) return null
  return partialPhrases.sort((left, right) =>
    wakeWordCount(right) - wakeWordCount(left) || right.length - left.length,
  )[0]
}

export function matchWakePhrase(transcript: string): RegExpMatchArray | null {
  return transcript.match(WAKE_PHRASE)
}

export function isPartialWakePhrase(transcript: string): boolean {
  return WAKE_PARTIAL.test(transcript)
}

/** Prefer a browser transcript that forms a complete, deterministic calculation. */
export function selectCommandAlternative(
  alternatives: readonly string[],
  isDeterministicCommand: (candidate: string) => boolean,
): string | null {
  const candidates = alternatives.map((candidate) => candidate.trim()).filter(Boolean)
  if (!candidates.length) return null
  return candidates.find(isDeterministicCommand) ?? candidates[0]
}
