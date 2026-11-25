'use strict'

/**
 * The owner's wake phrase, with the same narrow phonetic variants the Android app and the browser
 * companion accept ("yo", "yoh", "you", "yoo", "yeah", "yeh", "ya", "yah"). Three syllables are
 * required, so a single "you" in ordinary speech cannot wake Aura.
 */
const WAKE_TOKEN = '(?:yo|yoh|you|yoo|yeah|yeh|ya|yah)'
const WAKE_PHRASE = new RegExp(`(?:\\b${WAKE_TOKEN}(?:[\\s,.:;!?-]+${WAKE_TOKEN}){2}\\b|\\byoyoyo\\b)`, 'i')
const WAKE_STRIP = new RegExp(`^[\\s,.:;!?-]*(?:${WAKE_TOKEN}(?:[\\s,.:;!?-]+${WAKE_TOKEN}){2}|yoyoyo)[\\s,.:;!?-]*`, 'i')
const SLEEP_PHRASE = /\b(?:go to sleep|stand down|that'?s all|sleep mode)\b/i

/** True when the transcript contains the complete three-syllable wake phrase. */
function matchesWakePhrase(transcript) {
  return WAKE_PHRASE.test(String(transcript ?? ''))
}

/** The command that follows the wake phrase in the same utterance, or an empty string. */
function commandAfterWake(transcript) {
  return String(transcript ?? '').replace(WAKE_STRIP, '').trim()
}

function isSleepCommand(transcript) {
  return SLEEP_PHRASE.test(String(transcript ?? ''))
}

/**
 * Wake/sleep state for hands-free voice.
 *
 * Sleeping: only a complete wake phrase starts a turn, and Aura answers with the owner's
 * acknowledgement. Awake: every final transcript is a command until the session goes quiet or the
 * user says "go to sleep". The phrase and the command can arrive in one utterance or in two.
 */
class WakeSession {
  constructor({ acknowledgement = "I'll be back", idleMs = 120_000, now = () => Date.now() } = {}) {
    this.acknowledgement = acknowledgement
    this.idleMs = idleMs
    this.now = now
    this.awake = false
    // null means "no activity yet"; 0 is a valid timestamp, so it cannot be used as the sentinel.
    this.lastActivityAt = null
  }

  get state() {
    return this.awake ? 'awake' : 'sleeping'
  }

  reset() {
    this.awake = false
    this.lastActivityAt = null
  }

  sleep() {
    this.awake = false
    this.lastActivityAt = null
    return { action: 'sleep', command: '', reply: '' }
  }

  /**
   * @returns {{action:'wake'|'wake-command'|'command'|'sleep'|'ignore', command:string, reply:string}}
   */
  handleFinal(transcript, at = this.now()) {
    const text = String(transcript ?? '').trim()
    if (!text) return { action: 'ignore', command: '', reply: '' }

    if (this.awake && this.lastActivityAt !== null && at - this.lastActivityAt > this.idleMs) {
      this.awake = false
    }

    if (this.awake && isSleepCommand(text)) return this.sleep()

    if (!this.awake) {
      if (!matchesWakePhrase(text)) return { action: 'ignore', command: '', reply: '' }
      this.awake = true
      this.lastActivityAt = at
      const command = commandAfterWake(text)
      return {
        action: command ? 'wake-command' : 'wake',
        command,
        reply: this.acknowledgement,
      }
    }

    this.lastActivityAt = at
    const command = matchesWakePhrase(text) ? commandAfterWake(text) : text
    if (!command) return { action: 'ignore', command: '', reply: '' }
    if (isSleepCommand(command)) return this.sleep()
    return { action: 'command', command, reply: '' }
  }
}

module.exports = {
  WAKE_TOKEN,
  WAKE_PHRASE,
  SLEEP_PHRASE,
  matchesWakePhrase,
  commandAfterWake,
  isSleepCommand,
  WakeSession,
}
