'use client'

import { useCallback, useEffect, useRef, useState } from 'react'
import { BargeInPartialGuard, isLikelySpeechEcho, isPartialWakePhrase, matchWakePhrase, RecentSpeechEchoGuard, selectCommandAlternative, selectWakeAlternative } from './hands-free-policy'
import { simpleArithmeticAnswer } from './simple-arithmetic'
import { AUSTRIAN_VOICE_DESIGN_STYLES, AURA_VOICE_PREVIEW_TEXT, type AustrianVoiceDesignStyle } from './voice-design-styles'

type RecognitionAlternative = { transcript: string }
type RecognitionResult = ArrayLike<RecognitionAlternative> & { isFinal: boolean }
type RecognitionEvent = Event & { resultIndex: number; results: ArrayLike<RecognitionResult> }
type RecognitionErrorEvent = Event & { error: string; message?: string }
type OfflineRecognitionAvailability = 'available' | 'downloadable' | 'downloading' | 'unavailable'

type BrowserRecognition = {
  lang: string
  continuous: boolean
  interimResults: boolean
  maxAlternatives: number
  processLocally?: boolean
  onstart: (() => void) | null
  onspeechstart: (() => void) | null
  onspeechend: (() => void) | null
  onresult: ((event: RecognitionEvent) => void) | null
  onerror: ((event: RecognitionErrorEvent) => void) | null
  onend: (() => void) | null
  start: () => void
  stop: () => void
  abort: () => void
}

type RecognitionConstructor = {
  new (): BrowserRecognition
  available?: (options: { langs: string[]; processLocally: true }) => Promise<OfflineRecognitionAvailability>
  install?: (options: { langs: string[]; processLocally: true }) => Promise<boolean>
}
type SpeechWindow = Window & {
  SpeechRecognition?: RecognitionConstructor
  webkitSpeechRecognition?: RecognitionConstructor
}

export type HandsFreeStatus = 'off' | 'starting' | 'sleeping' | 'awake' | 'thinking' | 'speaking' | 'error'
export type HandsFreeVoice = { id: string; label: string; local: boolean; gender: 'male' | 'female' | 'other' }
export type VoiceGenderOverride = 'male' | 'female'
export type SpeechProvider = 'device' | 'elevenlabs'
export type ElevenLabsVoice = { id: string; name: string; category: string; gender: 'male' | 'female' | 'other'; accent: string }
export type ElevenLabsVoiceDesignPreview = { generatedVoiceId: string; audioBase64: string; index: number; style: AustrianVoiceDesignStyle; styleLabel: string }

const SAVED_VOICE_KEY = 'aura-speech-voice'
const SAVED_VOICE_RATE_KEY = 'aura-speech-rate'
const SAVED_VOICE_PITCH_KEY = 'aura-speech-pitch'
const VOICE_GENDER_OVERRIDES_KEY = 'aura-speech-gender-overrides'
const SPEECH_PROVIDER_KEY = 'aura-speech-provider'
const ELEVENLABS_VOICE_KEY = 'aura-elevenlabs-voice'
const AUSTRIAN_VOICE_STYLE_KEY = 'aura-austrian-voice-style'
const SELECTED_AUSTRIAN_PREVIEW_3_ID = 'TqK0pPhqb2Kaoa1VWUMI'
const OFFLINE_SPEECH_KEY = 'aura-offline-speech-enabled'
const OFFLINE_SPEECH_LANGUAGE_KEY = 'aura-offline-speech-language'
const COMMAND_TURN_SILENCE_MS = 1_800

function classifyVoice(name: string): HandsFreeVoice['gender'] {
  const hasVoiceHint = (hints: string[]) => new RegExp(`(?:^|[^a-z])(?:${hints.join('|')})(?:$|[^a-z])`, 'i').test(name)
  if (hasVoiceHint(['female', 'feminine', 'woman', 'women', 'zira', 'jenny', 'susan', 'aria', 'samantha', 'victoria', 'karen', 'moira', 'fiona', 'ava', 'allison'])) return 'female'
  if (hasVoiceHint(['male', 'masculine', 'man', 'men', 'david', 'mark', 'daniel', 'james', 'george', 'guy', 'ryan', 'thomas', 'oliver', 'alex'])) return 'male'
  return 'other'
}

function matchesAustrianVoiceStyle(name: string, style: AustrianVoiceDesignStyle) {
  switch (style) {
    case 'cinematic':
      return /cinematic/i.test(name) && /deep/i.test(name)
    case 'warm':
      return /warm/i.test(name) && /conversational/i.test(name)
    case 'raspy':
      return /raspy|gravelly/i.test(name)
  }
}

function readSavedVoiceGenderOverrides(): Partial<Record<string, VoiceGenderOverride>> {
  try {
    const saved = JSON.parse(window.localStorage.getItem(VOICE_GENDER_OVERRIDES_KEY) ?? '{}') as Record<string, unknown>
    return Object.fromEntries(
      Object.entries(saved).filter((entry): entry is [string, VoiceGenderOverride] =>
        Boolean(entry[0]) && (entry[1] === 'male' || entry[1] === 'female'),
      ),
    )
  } catch {
    window.localStorage.removeItem(VOICE_GENDER_OVERRIDES_KEY)
    return {}
  }
}

export function useHandsFree(onCommand: (command: string) => void, onNotice: (message: string) => void) {
  const [active, setActive] = useState(false)
  const [status, setStatus] = useState<HandsFreeStatus>('off')
  const [voices, setVoices] = useState<SpeechSynthesisVoice[]>([])
  const [voiceGenderOverrides, setVoiceGenderOverrides] = useState<Partial<Record<string, VoiceGenderOverride>>>({})
  const [selectedVoiceId, setSelectedVoiceId] = useState('')
  const [voiceRate, setVoiceRate] = useState(0.94)
  const [voicePitch, setVoicePitch] = useState(0.88)
  const [offlineSpeechEnabled, setOfflineSpeechEnabled] = useState(false)
  const [offlineSpeechBusy, setOfflineSpeechBusy] = useState(false)
  const [offlineSpeechStatus, setOfflineSpeechStatus] = useState('')
  const [speechProvider, setSpeechProviderState] = useState<SpeechProvider>('device')
  const [elevenLabsVoices, setElevenLabsVoices] = useState<ElevenLabsVoice[]>([])
  const [selectedElevenLabsVoiceId, setSelectedElevenLabsVoiceId] = useState('')
  const [elevenLabsVoicesBusy, setElevenLabsVoicesBusy] = useState(false)
  const [elevenLabsVoicesStatus, setElevenLabsVoicesStatus] = useState('')
  const [voiceDesignBusy, setVoiceDesignBusy] = useState(false)
  const [voiceDesignStyle, setVoiceDesignStyle] = useState<AustrianVoiceDesignStyle>('cinematic')
  const [voiceDesignPreviews, setVoiceDesignPreviews] = useState<ElevenLabsVoiceDesignPreview[]>([])
  const enabledRef = useRef(false)
  const pausedRef = useRef(false)
  const commandModeRef = useRef(false)
  const speakingRef = useRef(false)
  const spokenTextRef = useRef('')
  const bargeInPartialGuardRef = useRef(new BargeInPartialGuard())
  const recentSpeechEchoGuardRef = useRef(new RecentSpeechEchoGuard())
  const speechRunRef = useRef(0)
  const pendingWakeUntilRef = useRef(0)
  const pendingWakeTranscriptRef = useRef('')
  const pendingCommandSegmentsRef = useRef<string[]>([])
  const commandFlushTimerRef = useRef<number | null>(null)
  const startupNoticePendingRef = useRef(false)
  const speakRef = useRef<(text: string, keepAwake?: boolean, resumeWhenDone?: boolean) => Promise<void>>(async () => undefined)
  const recognitionLanguageRef = useRef('')
  const offlineSpeechEnabledRef = useRef(false)
  const offlineSpeechLanguageRef = useRef('en-US')
  const recognitionRef = useRef<BrowserRecognition | null>(null)
  const recognitionReadyRef = useRef(false)
  const restartTimerRef = useRef<number | null>(null)
  const startWatchdogRef = useRef<number | null>(null)
  const startupWaiterRef = useRef<((ready: boolean) => void) | null>(null)
  const startupWaitTimerRef = useRef<number | null>(null)
  const networkRetryCountRef = useRef(0)
  const remoteAudioRef = useRef<HTMLAudioElement | null>(null)
  const remoteAbortRef = useRef<AbortController | null>(null)
  const remoteObjectUrlRef = useRef<string | null>(null)
  const finishSpeechRef = useRef<((shouldResume: boolean) => void) | null>(null)
  const previewAudioRef = useRef<HTMLAudioElement | null>(null)
  const commandRef = useRef(onCommand)
  const noticeRef = useRef(onNotice)
  const transcriptRef = useRef<(transcript: string) => void>(() => undefined)
  commandRef.current = onCommand
  noticeRef.current = onNotice

  const clearRestart = useCallback(() => {
    if (restartTimerRef.current !== null) window.clearTimeout(restartTimerRef.current)
    restartTimerRef.current = null
  }, [])

  const clearStartWatchdog = useCallback(() => {
    if (startWatchdogRef.current !== null) window.clearTimeout(startWatchdogRef.current)
    startWatchdogRef.current = null
  }, [])

  const settleStartup = useCallback((ready: boolean) => {
    if (startupWaitTimerRef.current !== null) window.clearTimeout(startupWaitTimerRef.current)
    startupWaitTimerRef.current = null
    const resolve = startupWaiterRef.current
    startupWaiterRef.current = null
    resolve?.(ready)
  }, [])

  const clearPendingCommand = useCallback(() => {
    if (commandFlushTimerRef.current !== null) window.clearTimeout(commandFlushTimerRef.current)
    commandFlushTimerRef.current = null
    pendingCommandSegmentsRef.current = []
  }, [])

  const flushPendingCommand = useCallback(() => {
    if (commandFlushTimerRef.current !== null) window.clearTimeout(commandFlushTimerRef.current)
    commandFlushTimerRef.current = null
    const transcript = pendingCommandSegmentsRef.current.join(' ').trim()
    pendingCommandSegmentsRef.current = []
    if (transcript && enabledRef.current && commandModeRef.current) transcriptRef.current(transcript)
  }, [])

  const schedulePendingCommandFlush = useCallback(() => {
    if (!pendingCommandSegmentsRef.current.length) return
    if (commandFlushTimerRef.current !== null) window.clearTimeout(commandFlushTimerRef.current)
    commandFlushTimerRef.current = window.setTimeout(flushPendingCommand, COMMAND_TURN_SILENCE_MS)
  }, [flushPendingCommand])

  const appendPendingCommand = useCallback((segment: string) => {
    const clean = segment.trim()
    if (!clean) return
    pendingCommandSegmentsRef.current.push(clean)
    schedulePendingCommandFlush()
  }, [schedulePendingCommandFlush])

  const stopRecognition = useCallback(() => {
    clearRestart()
    clearStartWatchdog()
    clearPendingCommand()
    recognitionReadyRef.current = false
    settleStartup(false)
    const recognition = recognitionRef.current
    recognitionRef.current = null
    try { recognition?.abort() } catch { /* Already stopped by the browser. */ }
  }, [clearPendingCommand, clearRestart, clearStartWatchdog, settleStartup])

  const stopSpeechOutput = useCallback(() => {
    speechRunRef.current += 1
    recentSpeechEchoGuardRef.current.remember(spokenTextRef.current)
    speakingRef.current = false
    spokenTextRef.current = ''
    window.speechSynthesis?.cancel()
    remoteAbortRef.current?.abort()
    remoteAbortRef.current = null
    if (remoteAudioRef.current) {
      remoteAudioRef.current.onended = null
      remoteAudioRef.current.onerror = null
      remoteAudioRef.current.pause()
      remoteAudioRef.current.src = ''
      remoteAudioRef.current = null
    }
    if (previewAudioRef.current) {
      previewAudioRef.current.onended = null
      previewAudioRef.current.onerror = null
      previewAudioRef.current.pause()
      previewAudioRef.current.src = ''
      previewAudioRef.current = null
    }
    if (remoteObjectUrlRef.current) URL.revokeObjectURL(remoteObjectUrlRef.current)
    remoteObjectUrlRef.current = null
    finishSpeechRef.current?.(false)
    finishSpeechRef.current = null
  }, [])

  const pause = useCallback(() => {
    if (!enabledRef.current) return
    pausedRef.current = true
    setStatus('thinking')
    stopRecognition()
    if (speakingRef.current) stopSpeechOutput()
  }, [stopRecognition, stopSpeechOutput])

  const startRecognition = useCallback(() => {
    if (!enabledRef.current || pausedRef.current || recognitionRef.current) return
    const speechWindow = window as SpeechWindow
    const Recognition = speechWindow.SpeechRecognition ?? speechWindow.webkitSpeechRecognition
    if (!Recognition) {
      enabledRef.current = false
      setActive(false)
      setStatus('error')
      noticeRef.current('Hands-free speech recognition is not supported in this browser. Use Microsoft Edge or Google Chrome.')
      settleStartup(false)
      return
    }

    const recognition = new Recognition()
    recognition.lang = offlineSpeechEnabledRef.current
      ? offlineSpeechLanguageRef.current
      : recognitionLanguageRef.current || navigator.language || 'en-US'
    recognition.continuous = true
    recognition.interimResults = true
    // Browser speech services sometimes return a different spelling for a short
    // wake phrase. Keep several hypotheses and prefer one that actually contains
    // the wake phrase instead of silently dropping the utterance.
    recognition.maxAlternatives = 5
    if (offlineSpeechEnabledRef.current) {
      if ('processLocally' in recognition) {
        recognition.processLocally = true
      } else {
        offlineSpeechEnabledRef.current = false
        setOfflineSpeechEnabled(false)
        window.localStorage.removeItem(OFFLINE_SPEECH_KEY)
        setOfflineSpeechStatus('This browser no longer supports offline speech. Aura is using its browser speech service.')
      }
    }
    recognition.onstart = () => {
      if (recognitionRef.current !== recognition || !enabledRef.current) return
      clearStartWatchdog()
      recognitionReadyRef.current = true
      settleStartup(true)
      setStatus(speakingRef.current ? 'speaking' : commandModeRef.current ? 'awake' : 'sleeping')
      if (networkRetryCountRef.current > 0) {
        noticeRef.current('Aura’s microphone reconnected. Say “Yo, yo, yo” followed by a command.')
      }
      if (startupNoticePendingRef.current) {
        startupNoticePendingRef.current = false
        noticeRef.current(offlineSpeechEnabledRef.current
          ? 'Hands-free is ready with on-device speech. Say “Yo, yo, yo” and speak naturally. Say “go to sleep” when you are finished.'
          : 'Hands-free is ready. Say “Yo, yo, yo” and speak naturally. Say “go to sleep” when you are finished.')
      }
    }
    recognition.onspeechstart = () => {
      if (commandModeRef.current && commandFlushTimerRef.current !== null) {
        window.clearTimeout(commandFlushTimerRef.current)
        commandFlushTimerRef.current = null
      }
    }
    recognition.onspeechend = () => {
      if (commandModeRef.current) schedulePendingCommandFlush()
    }
    recognition.onresult = (event) => {
      for (let index = event.resultIndex; index < event.results.length; index += 1) {
        const result = event.results[index]
        if (!result) continue
        if (!result.isFinal) {
          if (speakingRef.current && commandModeRef.current) {
            const partials = Array.from({ length: result.length }, (_, alternativeIndex) =>
              result[alternativeIndex]?.transcript?.trim() ?? '',
            ).filter(Boolean)
            const partial = partials.find((candidate) =>
              !isLikelySpeechEcho(spokenTextRef.current, candidate),
            ) ?? partials.sort((left, right) => right.length - left.length)[0]
            if (partial && bargeInPartialGuardRef.current.shouldPauseFor(spokenTextRef.current, partial)) {
              // Stop speech as soon as the browser has twice confirmed a stable
              // non-echo user partial. Keep recognition running so the final
              // transcript still enters the existing command/context pipeline.
              stopSpeechOutput()
              commandRef.current('__aura_interrupt__')
              setStatus('awake')
            }
          } else if (!speakingRef.current) {
            bargeInPartialGuardRef.current.reset()
          }
          if (commandModeRef.current && commandFlushTimerRef.current !== null) {
            window.clearTimeout(commandFlushTimerRef.current)
            commandFlushTimerRef.current = null
          }
          continue
        }
        bargeInPartialGuardRef.current.reset()
        networkRetryCountRef.current = 0
        const alternatives = Array.from({ length: result.length }, (_, alternativeIndex) => result[alternativeIndex]?.transcript?.trim() ?? '').filter(Boolean)
        const userAlternatives = alternatives.filter((candidate) =>
          !(speakingRef.current && isLikelySpeechEcho(spokenTextRef.current, candidate)) &&
          !recentSpeechEchoGuardRef.current.isEcho(candidate),
        )
        if (!userAlternatives.length) continue
        if (commandModeRef.current) {
          appendPendingCommand(selectCommandAlternative(
            userAlternatives,
            (candidate) => simpleArithmeticAnswer(candidate) !== null,
          ) ?? userAlternatives[0])
          continue
        }
        const hasPendingWake = Date.now() <= pendingWakeUntilRef.current && pendingWakeTranscriptRef.current.length > 0
        const transcript = selectWakeAlternative(
          userAlternatives,
          hasPendingWake,
          (candidate) => simpleArithmeticAnswer(candidate) !== null,
        )
        if (transcript) transcriptRef.current(transcript)
      }
    }
    recognition.onerror = (event) => {
      clearStartWatchdog()
      if (event.error === 'no-speech' || event.error === 'aborted') return
      if (event.error === 'network') {
        recognitionReadyRef.current = false
        const retryCount = ++networkRetryCountRef.current
        const retryDelay = Math.min(10_000, 750 * (2 ** Math.min(retryCount - 1, 4)))
        clearRestart()
        clearStartWatchdog()
        const failedRecognition = recognitionRef.current
        recognitionRef.current = null
        try { failedRecognition?.abort() } catch { /* The browser already stopped it. */ }
        pausedRef.current = true
        setStatus('starting')
        if (retryCount === 2 || retryCount % 4 === 0) {
          noticeRef.current(offlineSpeechEnabledRef.current
            ? 'On-device speech stopped unexpectedly. Aura is retrying the microphone.'
            : 'The browser speech service timed out. Aura is retrying. Set up offline speech in Aura Settings, or open Aura directly in Chrome or Edge and allow microphone access.')
        }
        restartTimerRef.current = window.setTimeout(() => {
          if (!enabledRef.current) return
          pausedRef.current = false
          startRecognition()
        }, retryDelay)
        return
      }
      if (event.error === 'language-not-supported' && recognition.lang.toLowerCase() !== 'en-us') {
        recognitionLanguageRef.current = 'en-US'
        noticeRef.current('Your browser speech service does not support its selected language. Aura is retrying in English (US).')
        return
      }
      startupNoticePendingRef.current = false
      recognitionReadyRef.current = false
      settleStartup(false)
      enabledRef.current = false
      pausedRef.current = true
      commandModeRef.current = false
      setActive(false)
      setStatus('error')
      stopRecognition()
      if (event.error === 'not-allowed' || event.error === 'service-not-allowed' || event.error === 'audio-capture') {
        noticeRef.current('Aura needs microphone access. Allow it for this site in your browser settings, then turn Hands-free on again.')
      } else {
        noticeRef.current('The browser speech service stopped. Check your connection and turn Hands-free on again.')
      }
    }
    recognition.onend = () => {
      clearStartWatchdog()
      if (recognitionRef.current === recognition) recognitionRef.current = null
      recognitionReadyRef.current = false
      if (!enabledRef.current || pausedRef.current) return
      if (commandModeRef.current) schedulePendingCommandFlush()
      clearRestart()
      restartTimerRef.current = window.setTimeout(startRecognition, 320)
    }
    recognitionRef.current = recognition
    setStatus('starting')
    startWatchdogRef.current = window.setTimeout(() => {
      if (recognitionRef.current !== recognition || !enabledRef.current) return
      enabledRef.current = false
      pausedRef.current = true
      commandModeRef.current = false
      pendingWakeUntilRef.current = 0
      startupNoticePendingRef.current = false
      setActive(false)
      setStatus('error')
      stopRecognition()
      noticeRef.current('Aura has not started listening yet. Check Chrome’s microphone permission for this site, then turn Hands-free on again.')
    }, 20_000)
    try {
      recognition.start()
    } catch {
      clearStartWatchdog()
      startupNoticePendingRef.current = false
      if (recognitionRef.current === recognition) recognitionRef.current = null
      enabledRef.current = false
      recognitionReadyRef.current = false
      setActive(false)
      setStatus('error')
      settleStartup(false)
      noticeRef.current('Aura could not start microphone listening. Check browser microphone permission and try again.')
    }
  }, [appendPendingCommand, clearRestart, clearStartWatchdog, schedulePendingCommandFlush, settleStartup, stopRecognition, stopSpeechOutput])

  const resume = useCallback((keepAwake = commandModeRef.current) => {
    if (!enabledRef.current) return
    if (!pausedRef.current && recognitionRef.current) {
      setStatus(speakingRef.current ? 'speaking' : commandModeRef.current ? 'awake' : 'sleeping')
      return
    }
    pausedRef.current = false
    commandModeRef.current = keepAwake
    pendingWakeUntilRef.current = 0
    setStatus('starting')
    clearRestart()
    restartTimerRef.current = window.setTimeout(startRecognition, 250)
  }, [clearRestart, startRecognition])

  const sendRecognizedCommand = useCallback((command: string) => {
    pause()
    commandRef.current(command)
  }, [pause])

  const handleTranscript = useCallback((transcript: string) => {
    if (!commandModeRef.current) {
      const hasRecentPartial = Date.now() <= pendingWakeUntilRef.current && pendingWakeTranscriptRef.current.length > 0
      const combinedTranscript = hasRecentPartial
        ? `${pendingWakeTranscriptRef.current} ${transcript}`.trim()
        : transcript.trim()
      const wakeMatch = matchWakePhrase(combinedTranscript)
      if (!wakeMatch) {
        if (isPartialWakePhrase(combinedTranscript)) {
          pendingWakeTranscriptRef.current = combinedTranscript
          pendingWakeUntilRef.current = Date.now() + 4_000
          return
        }
        pendingWakeUntilRef.current = 0
        pendingWakeTranscriptRef.current = ''
        return
      }
      pendingWakeUntilRef.current = 0
      pendingWakeTranscriptRef.current = ''
      commandModeRef.current = true
      setStatus('awake')
      const command = combinedTranscript.slice((wakeMatch.index ?? 0) + wakeMatch[0].length).replace(/^[\s,.:;!?-]+/, '').trim()
      if (command) sendRecognizedCommand(command)
      else {
        noticeRef.current('Aura heard the wake phrase and is listening. Say your request now.')
        void speakRef.current('I’m listening. What do you need?', true, true)
      }
      return
    }

    const command = transcript.replace(matchWakePhrase(transcript)?.[0] ?? '', '').replace(/^[\s,.:;!?-]+/, '').trim()
    const sleepCommand = command.toLocaleLowerCase().replace(/[.!?]+$/g, '').trim()
    if (/^(?:go to sleep|sleep|stop listening|that's all|that is all)$/.test(sleepCommand)) {
      commandModeRef.current = false
      setStatus('sleeping')
      if (speakingRef.current) {
        commandRef.current('__aura_sleep__')
        pause()
        resume(false)
      }
      return
    }
    if (command) {
      sendRecognizedCommand(command)
    } else if (speakingRef.current) {
      commandRef.current('__aura_interrupt__')
      pause()
      resume(true)
    }
  }, [pause, resume, sendRecognizedCommand])
  transcriptRef.current = handleTranscript

  useEffect(() => {
    const savedGenderOverrides = readSavedVoiceGenderOverrides()
    setVoiceGenderOverrides(savedGenderOverrides)
    const savedAustrianStyle = window.localStorage.getItem(AUSTRIAN_VOICE_STYLE_KEY)
    if (savedAustrianStyle && Object.hasOwn(AUSTRIAN_VOICE_DESIGN_STYLES, savedAustrianStyle)) {
      setVoiceDesignStyle(savedAustrianStyle as AustrianVoiceDesignStyle)
    }
    const savedProvider = window.localStorage.getItem(SPEECH_PROVIDER_KEY)
    if (savedProvider === 'device' || savedProvider === 'elevenlabs') setSpeechProviderState(savedProvider)
    setSelectedElevenLabsVoiceId(window.localStorage.getItem(ELEVENLABS_VOICE_KEY) ?? '')
    const savedOfflineSpeech = window.localStorage.getItem(OFFLINE_SPEECH_KEY) === 'true'
    offlineSpeechEnabledRef.current = savedOfflineSpeech
    setOfflineSpeechEnabled(savedOfflineSpeech)
    offlineSpeechLanguageRef.current = window.localStorage.getItem(OFFLINE_SPEECH_LANGUAGE_KEY) || 'en-US'
    const savedRate = Number(window.localStorage.getItem(SAVED_VOICE_RATE_KEY))
    const savedPitch = Number(window.localStorage.getItem(SAVED_VOICE_PITCH_KEY))
    if (Number.isFinite(savedRate) && savedRate >= 0.8 && savedRate <= 1.2) setVoiceRate(savedRate)
    if (Number.isFinite(savedPitch) && savedPitch >= 0.8 && savedPitch <= 1.2) setVoicePitch(savedPitch)
    if (!('speechSynthesis' in window)) return
    const refreshVoices = () => {
      const available = window.speechSynthesis.getVoices()
      setVoices(available)
      const savedVoiceId = window.localStorage.getItem(SAVED_VOICE_KEY) ?? ''
      const genderOf = (voice: SpeechSynthesisVoice) =>
        savedGenderOverrides[`device:${voice.voiceURI}`] ?? classifyVoice(voice.name)
      const isEnglish = (voice: SpeechSynthesisVoice) => voice.lang.toLowerCase().startsWith('en')
      const preferredMaleVoice = available.find((voice) => genderOf(voice) === 'male' && isEnglish(voice) && voice.localService) ??
        available.find((voice) => genderOf(voice) === 'male' && isEnglish(voice)) ??
        available.find((voice) => genderOf(voice) === 'male' && voice.localService) ??
        available.find((voice) => genderOf(voice) === 'male')
      const preferredFemaleVoice = available.find((voice) => genderOf(voice) === 'female')
      const preferredVoice = preferredMaleVoice ?? preferredFemaleVoice ?? available[0]
      setSelectedVoiceId(available.some((voice) => voice.voiceURI === savedVoiceId)
        ? savedVoiceId
        : preferredVoice?.voiceURI ?? '')
    }
    refreshVoices()
    window.speechSynthesis.addEventListener('voiceschanged', refreshVoices)
    return () => window.speechSynthesis.removeEventListener('voiceschanged', refreshVoices)
  }, [])

  const prepareOfflineSpeechRecognition = useCallback(async () => {
    const speechWindow = window as SpeechWindow
    const Recognition = speechWindow.SpeechRecognition ?? speechWindow.webkitSpeechRecognition
    if (!Recognition?.available || !Recognition.install) {
      setOfflineSpeechStatus('Offline speech is not supported by this browser. Use the latest Chrome or Edge, then try again.')
      return
    }

    setOfflineSpeechBusy(true)
    setOfflineSpeechStatus('Checking for an English offline speech pack…')
    try {
      const language = 'en-US'
      const availability = await Recognition.available({ langs: [language], processLocally: true })
      if (availability === 'unavailable') {
        setOfflineSpeechStatus('This browser cannot provide an English offline speech pack on this PC. Browser speech remains available when its speech service is reachable.')
        return
      }

      if (availability !== 'available') {
        setOfflineSpeechStatus('Downloading the English speech pack to this PC. This is a one-time download…')
        const installed = await Recognition.install({ langs: [language], processLocally: true })
        if (!installed) {
          setOfflineSpeechStatus('Chrome could not install the offline speech pack. Check the PC internet connection and try again.')
          return
        }
      }

      offlineSpeechLanguageRef.current = language
      offlineSpeechEnabledRef.current = true
      recognitionLanguageRef.current = language
      window.localStorage.setItem(OFFLINE_SPEECH_LANGUAGE_KEY, language)
      window.localStorage.setItem(OFFLINE_SPEECH_KEY, 'true')
      setOfflineSpeechEnabled(true)
      setOfflineSpeechStatus('Offline English speech is ready on this PC. Aura will keep microphone audio on-device.')
      if (enabledRef.current) {
        pausedRef.current = true
        stopRecognition()
        pausedRef.current = false
        startRecognition()
      }
    } catch {
      setOfflineSpeechStatus('Aura could not prepare offline speech. This browser may block the on-device speech feature; open Aura directly in Chrome or Edge and try again.')
    } finally {
      setOfflineSpeechBusy(false)
    }
  }, [startRecognition, stopRecognition])

  const useBrowserSpeechRecognition = useCallback(() => {
    offlineSpeechEnabledRef.current = false
    setOfflineSpeechEnabled(false)
    window.localStorage.removeItem(OFFLINE_SPEECH_KEY)
    setOfflineSpeechStatus('Using the browser speech service. This option may need an internet connection.')
    if (enabledRef.current) {
      pausedRef.current = true
      stopRecognition()
      pausedRef.current = false
      startRecognition()
    }
  }, [startRecognition, stopRecognition])

  const selectVoice = useCallback((voiceId: string) => {
    setSelectedVoiceId(voiceId)
    if (voiceId) window.localStorage.setItem(SAVED_VOICE_KEY, voiceId)
    else window.localStorage.removeItem(SAVED_VOICE_KEY)
    // Choosing a Windows/browser voice must make it Aura's active provider,
    // not merely the fallback voice used when ElevenLabs is unavailable.
    setSpeechProviderState('device')
    window.localStorage.setItem(SPEECH_PROVIDER_KEY, 'device')
  }, [])

  const setVoiceGenderOverride = useCallback((provider: 'device' | 'elevenlabs', voiceId: string, gender: VoiceGenderOverride | null) => {
    if (!voiceId) return
    const overrideKey = `${provider}:${voiceId}`
    const next = { ...voiceGenderOverrides }
    if (gender) next[overrideKey] = gender
    else delete next[overrideKey]
    setVoiceGenderOverrides(next)
    try {
      window.localStorage.setItem(VOICE_GENDER_OVERRIDES_KEY, JSON.stringify(next))
    } catch {
      noticeRef.current('Aura could not save that voice label in this browser.')
    }
  }, [voiceGenderOverrides])

  const selectSpeechProvider = useCallback((value: SpeechProvider) => {
    setSpeechProviderState(value)
    window.localStorage.setItem(SPEECH_PROVIDER_KEY, value)
  }, [])

  const selectVoiceDesignStyle = useCallback((style: AustrianVoiceDesignStyle) => {
    setVoiceDesignStyle(style)
    try {
      window.localStorage.setItem(AUSTRIAN_VOICE_STYLE_KEY, style)
    } catch {
      noticeRef.current('Aura could not save that Austrian voice style in this browser.')
    }
    const effectiveGender = (voice: ElevenLabsVoice) => voiceGenderOverrides[`elevenlabs:${voice.id}`] ?? voice.gender
    const matchingVoice = elevenLabsVoices.find((voice) =>
      effectiveGender(voice) === 'male' &&
      (/austrian/i.test(voice.accent) || /austrian/i.test(voice.name)) &&
      matchesAustrianVoiceStyle(voice.name, style),
    )
    if (matchingVoice) {
      setSelectedElevenLabsVoiceId(matchingVoice.id)
      window.localStorage.setItem(ELEVENLABS_VOICE_KEY, matchingVoice.id)
      setSpeechProviderState('elevenlabs')
      window.localStorage.setItem(SPEECH_PROVIDER_KEY, 'elevenlabs')
      setElevenLabsVoicesStatus(`Selected Male · Austrian German · ${AUSTRIAN_VOICE_DESIGN_STYLES[style].label}. Aura will use this voice for replies.`)
    } else {
      setElevenLabsVoicesStatus(`Saved the ${AUSTRIAN_VOICE_DESIGN_STYLES[style].label.toLowerCase()} style. There isn't a matching saved Austrian voice yet. Create three samples, preview one, then save it under Male voices.`)
    }
  }, [elevenLabsVoices, voiceGenderOverrides])

  const selectElevenLabsVoice = useCallback((voiceId: string) => {
    setSelectedElevenLabsVoiceId(voiceId)
    if (voiceId) window.localStorage.setItem(ELEVENLABS_VOICE_KEY, voiceId)
    else window.localStorage.removeItem(ELEVENLABS_VOICE_KEY)
    if (voiceId) {
      setSpeechProviderState('elevenlabs')
      window.localStorage.setItem(SPEECH_PROVIDER_KEY, 'elevenlabs')
    }
  }, [])

  const refreshElevenLabsVoices = useCallback(async (): Promise<ElevenLabsVoice[]> => {
    setElevenLabsVoicesBusy(true)
    setElevenLabsVoicesStatus('Loading your ElevenLabs voices…')
    try {
      const response = await fetch('/api/elevenlabs/voices', { cache: 'no-store' })
      const payload = await response.json() as { voices?: unknown; error?: unknown }
      if (!response.ok) throw new Error(typeof payload.error === 'string' ? payload.error : 'Aura could not load ElevenLabs voices.')
      const available = Array.isArray(payload.voices) ? payload.voices.filter((voice): voice is ElevenLabsVoice =>
        Boolean(voice && typeof voice === 'object' &&
          typeof (voice as ElevenLabsVoice).id === 'string' &&
          typeof (voice as ElevenLabsVoice).name === 'string' &&
          ((voice as ElevenLabsVoice).gender === 'male' || (voice as ElevenLabsVoice).gender === 'female' || (voice as ElevenLabsVoice).gender === 'other')),
      ) : []
      setElevenLabsVoices(available)
      const storedId = window.localStorage.getItem(ELEVENLABS_VOICE_KEY) ?? ''
      const effectiveGender = (voice: ElevenLabsVoice) => voiceGenderOverrides[`elevenlabs:${voice.id}`] ?? voice.gender
      const labeledVoices = available.filter((voice) => effectiveGender(voice) !== 'other')
      const isAustrian = (voice: ElevenLabsVoice) =>
        /austrian/i.test(voice.accent) || /austrian/i.test(voice.name)
      const preferredAustrianDeepMale = available.find((voice) =>
        effectiveGender(voice) === 'male' && isAustrian(voice) &&
        /deep/i.test(voice.name) && /cinematic/i.test(voice.name),
      ) ?? available.find((voice) =>
        effectiveGender(voice) === 'male' && isAustrian(voice) && /deep/i.test(voice.name),
      )
      const preferredAustrianStyleVoice = available.find((voice) =>
        effectiveGender(voice) === 'male' && isAustrian(voice) &&
        matchesAustrianVoiceStyle(voice.name, voiceDesignStyle),
      )
      const preferred = available.find((voice) => voice.id === storedId) ??
        preferredAustrianStyleVoice ??
        preferredAustrianDeepMale ??
        available.find((voice) => effectiveGender(voice) === 'male' && isAustrian(voice)) ??
        labeledVoices.find((voice) => effectiveGender(voice) === 'male') ?? labeledVoices[0] ?? available[0]
      selectElevenLabsVoice(preferred?.id ?? '')
      setElevenLabsVoicesStatus(available.length
        ? `Loaded ${available.length} voices. Selected ${preferred ? `${effectiveGender(preferred) === 'other' ? 'unlabelled' : effectiveGender(preferred)}${preferred.accent ? ` · ${preferred.accent}` : ''} · ${preferred.name}` : 'no voice'}. You can choose another under Male or Female voices.`
        : 'No saved voices were returned. Save a voice in ElevenLabs or create Aura’s Austrian samples, then load again.')
      return available
    } catch (error) {
      setElevenLabsVoices([])
      setElevenLabsVoicesStatus(error instanceof Error ? error.message : 'Aura could not load ElevenLabs voices.')
      return []
    } finally {
      setElevenLabsVoicesBusy(false)
    }
  }, [selectElevenLabsVoice, voiceDesignStyle, voiceGenderOverrides])

  const createAustrianDeepMaleVoice = useCallback(async () => {
    const style = voiceDesignStyle
    const styleLabel = AUSTRIAN_VOICE_DESIGN_STYLES[style].label
    setVoiceDesignBusy(true)
    setElevenLabsVoicesStatus(`Creating three ${styleLabel.toLowerCase()} Austrian male samples. This uses ElevenLabs credits…`)
    setVoiceDesignPreviews([])
    try {
      const response = await fetch('/api/elevenlabs/design', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ action: 'design', style }),
        cache: 'no-store',
      })
      const payload = await response.json() as { previews?: unknown; error?: unknown }
      if (!response.ok) throw new Error(typeof payload.error === 'string' ? payload.error : 'Aura could not create voice samples.')
      const previews = Array.isArray(payload.previews) ? payload.previews.filter((preview): preview is ElevenLabsVoiceDesignPreview =>
        Boolean(preview && typeof preview === 'object' &&
          typeof (preview as ElevenLabsVoiceDesignPreview).generatedVoiceId === 'string' &&
          typeof (preview as ElevenLabsVoiceDesignPreview).audioBase64 === 'string' &&
          (preview as ElevenLabsVoiceDesignPreview).style === style &&
          (preview as ElevenLabsVoiceDesignPreview).styleLabel === styleLabel &&
          [1, 2, 3].includes((preview as ElevenLabsVoiceDesignPreview).index)),
      ) : []
      if (!previews.length) throw new Error('ElevenLabs returned no playable voice samples.')
      setVoiceDesignPreviews(previews)
      setElevenLabsVoicesStatus(`Preview a ${styleLabel.toLowerCase()} sample, then save the one you want under Male voices.`)
    } catch (error) {
      setElevenLabsVoicesStatus(error instanceof Error ? error.message : 'Aura could not create voice samples.')
    } finally {
      setVoiceDesignBusy(false)
    }
  }, [voiceDesignStyle])

  const previewVoiceDesign = useCallback((preview: ElevenLabsVoiceDesignPreview) => {
    stopSpeechOutput()
    try {
      const binary = window.atob(preview.audioBase64)
      const bytes = Uint8Array.from(binary, (character) => character.charCodeAt(0))
      const url = URL.createObjectURL(new Blob([bytes], { type: 'audio/mpeg' }))
      remoteObjectUrlRef.current = url
      const audio = new Audio(url)
      previewAudioRef.current = audio
      const cleanup = () => {
        if (previewAudioRef.current === audio) previewAudioRef.current = null
        if (remoteObjectUrlRef.current === url) {
          URL.revokeObjectURL(url)
          remoteObjectUrlRef.current = null
        }
      }
      audio.onended = () => {
        cleanup()
        setElevenLabsVoicesStatus('Voice sample finished.')
      }
      audio.onerror = () => {
        cleanup()
        setElevenLabsVoicesStatus('Aura could not play this voice sample. Check the PC sound output.')
      }
      void audio.play().catch((error: unknown) => {
        cleanup()
        setElevenLabsVoicesStatus(error instanceof Error ? error.message : 'Aura could not play this voice sample.')
      })
    } catch (error) {
      setElevenLabsVoicesStatus(error instanceof Error ? error.message : 'Aura could not read this voice sample.')
    }
  }, [stopSpeechOutput])

  const saveVoiceDesign = useCallback(async (preview: ElevenLabsVoiceDesignPreview) => {
    setVoiceDesignBusy(true)
    setElevenLabsVoicesStatus('Saving the selected voice to ElevenLabs…')
    try {
      const existingVoices = await refreshElevenLabsVoices()
      const existingVoice = existingVoices.find((voice) => voice.id === preview.generatedVoiceId)
      if (existingVoice) {
        selectElevenLabsVoice(existingVoice.id)
        setVoiceDesignPreviews((current) => current.filter((candidate) => candidate.generatedVoiceId !== preview.generatedVoiceId))
        setElevenLabsVoicesStatus(`Selected the existing ${existingVoice.name} voice. No duplicate voice was saved.`)
        return
      }
      const response = await fetch('/api/elevenlabs/design', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ action: 'save', generatedVoiceId: preview.generatedVoiceId, index: preview.index, style: preview.style }),
        cache: 'no-store',
      })
      const payload = await response.json() as { voiceId?: unknown; error?: unknown }
      if (!response.ok || typeof payload.voiceId !== 'string') {
        throw new Error(typeof payload.error === 'string' ? payload.error : 'Aura could not save this voice.')
      }
      const voiceId = payload.voiceId
      await refreshElevenLabsVoices()
      setElevenLabsVoices((current) => current.some((voice) => voice.id === voiceId) ? current : [{
        id: voiceId,
        name: `${AUSTRIAN_VOICE_DESIGN_STYLES[preview.style].voiceName} ${preview.index}`,
        category: 'generated',
        gender: 'male',
        accent: 'Austrian German',
      }, ...current])
      selectElevenLabsVoice(voiceId)
      setVoiceDesignPreviews((current) => current.filter((candidate) => candidate.generatedVoiceId !== preview.generatedVoiceId))
      setElevenLabsVoicesStatus(`Saved and selected ${AUSTRIAN_VOICE_DESIGN_STYLES[preview.style].voiceName} ${preview.index}. It is listed under Male voices.`)
    } catch (error) {
      setElevenLabsVoicesStatus(error instanceof Error ? error.message : 'Aura could not save this voice.')
    } finally {
      setVoiceDesignBusy(false)
    }
  }, [refreshElevenLabsVoices, selectElevenLabsVoice])

  const saveSelectedAustrianPreview3 = useCallback(async () => {
    await saveVoiceDesign({
      generatedVoiceId: SELECTED_AUSTRIAN_PREVIEW_3_ID,
      audioBase64: '',
      index: 3,
      style: 'cinematic',
      styleLabel: AUSTRIAN_VOICE_DESIGN_STYLES.cinematic.label,
    })
  }, [saveVoiceDesign])

  const setSpeechRate = useCallback((rate: number) => {
    const safeRate = Math.min(1.2, Math.max(0.8, rate))
    setVoiceRate(safeRate)
    window.localStorage.setItem(SAVED_VOICE_RATE_KEY, String(safeRate))
  }, [])

  const setSpeechPitch = useCallback((pitch: number) => {
    const safePitch = Math.min(1.2, Math.max(0.8, pitch))
    setVoicePitch(safePitch)
    window.localStorage.setItem(SAVED_VOICE_PITCH_KEY, String(safePitch))
  }, [])

  const selectDeepMaleVoice = useCallback(() => {
    const genderOf = (voice: SpeechSynthesisVoice) => voiceGenderOverrides[`device:${voice.voiceURI}`] ?? classifyVoice(voice.name)
    const isEnglish = (voice: SpeechSynthesisVoice) => voice.lang.toLowerCase().startsWith('en')
    const deepVoice = voices.find((voice) => genderOf(voice) === 'male' && isEnglish(voice) && voice.localService) ??
      voices.find((voice) => genderOf(voice) === 'male' && isEnglish(voice)) ??
      voices.find((voice) => genderOf(voice) === 'male' && voice.localService) ??
      voices.find((voice) => genderOf(voice) === 'male')
    selectVoice(deepVoice?.voiceURI ?? '')
    setSpeechRate(0.94)
    setSpeechPitch(0.88)
    noticeRef.current(deepVoice
      ? `Selected ${deepVoice.name} with a lower, slower delivery.`
      : 'Lowered the pitch and speed. This device has no clearly labeled male voice installed.')
  }, [selectVoice, setSpeechPitch, setSpeechRate, voiceGenderOverrides, voices])

  const previewVoice = useCallback(() => {
    const selectedElevenLabsVoiceIsAvailable = elevenLabsVoices.some((voice) => voice.id === selectedElevenLabsVoiceId)
    if (speechProvider === 'elevenlabs' && selectedElevenLabsVoiceIsAvailable) {
      stopSpeechOutput()
      const controller = new AbortController()
      remoteAbortRef.current = controller
      void (async () => {
        try {
          const response = await fetch('/api/elevenlabs/speech', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ text: AURA_VOICE_PREVIEW_TEXT, voiceId: selectedElevenLabsVoiceId, speed: voiceRate }),
            signal: controller.signal,
            cache: 'no-store',
          })
          if (!response.ok) {
            const payload = await response.json() as { error?: unknown }
            throw new Error(typeof payload.error === 'string' ? payload.error : `ElevenLabs returned ${response.status}.`)
          }
          const url = URL.createObjectURL(await response.blob())
          remoteObjectUrlRef.current = url
          const audio = new Audio(url)
          previewAudioRef.current = audio
          const cleanup = () => {
            if (previewAudioRef.current === audio) previewAudioRef.current = null
            if (remoteObjectUrlRef.current === url) {
              URL.revokeObjectURL(url)
              remoteObjectUrlRef.current = null
            }
            if (remoteAbortRef.current === controller) remoteAbortRef.current = null
          }
          audio.onended = () => {
            cleanup()
            noticeRef.current('Voice preview finished.')
          }
          audio.onerror = () => {
            cleanup()
            noticeRef.current('Aura could not play the ElevenLabs preview. Check the PC sound output.')
          }
          await audio.play()
        } catch (error) {
          if (!controller.signal.aborted) noticeRef.current(error instanceof Error ? error.message : 'Aura could not preview this ElevenLabs voice.')
          if (remoteAbortRef.current === controller) remoteAbortRef.current = null
        }
      })()
      return
    }
    if (speechProvider === 'elevenlabs') {
      noticeRef.current('No ElevenLabs voice is loaded on this PC. Previewing the selected PC voice instead.')
    }
    if (!('speechSynthesis' in window)) {
      noticeRef.current('This browser does not provide spoken replies.')
      return
    }
    stopSpeechOutput()
    const utterance = new SpeechSynthesisUtterance(AURA_VOICE_PREVIEW_TEXT)
    utterance.voice = voices.find((voice) => voice.voiceURI === selectedVoiceId) ?? null
    utterance.rate = voiceRate
    utterance.pitch = voicePitch
    utterance.onerror = (event) => {
      const reason = (event as SpeechSynthesisErrorEvent).error
      noticeRef.current(reason === 'not-allowed'
        ? 'Chrome blocked Aura’s spoken reply. Click Preview once, then try hands-free again.'
        : 'Chrome could not play Aura’s selected voice. Choose Browser default voice in Settings and try Preview again.')
    }
    utterance.onend = () => noticeRef.current('Voice preview finished.')
    window.speechSynthesis.resume()
    window.speechSynthesis.speak(utterance)
  }, [selectedVoiceId, selectedElevenLabsVoiceId, elevenLabsVoices, speechProvider, stopSpeechOutput, voices, voicePitch, voiceRate])

  const toggle = useCallback(() => {
    if (enabledRef.current) {
      enabledRef.current = false
      pausedRef.current = true
      commandModeRef.current = false
      pendingWakeUntilRef.current = 0
      pendingWakeTranscriptRef.current = ''
      recognitionReadyRef.current = false
      startupNoticePendingRef.current = false
      settleStartup(false)
      setActive(false)
      setStatus('off')
      stopRecognition()
      stopSpeechOutput()
      return
    }

    const speechWindow = window as SpeechWindow
    if (!(speechWindow.SpeechRecognition ?? speechWindow.webkitSpeechRecognition)) {
      setStatus('error')
      noticeRef.current('Hands-free speech recognition is not supported in this browser. Use Microsoft Edge or Google Chrome.')
      return
    }
    enabledRef.current = true
    pausedRef.current = false
    commandModeRef.current = false
    pendingWakeUntilRef.current = 0
    pendingWakeTranscriptRef.current = ''
    recognitionLanguageRef.current = navigator.language || 'en-US'
    startupNoticePendingRef.current = true
    setActive(true)
    setStatus('starting')
    noticeRef.current('Starting hands-free. If Chrome asks, allow microphone access. Aura will show “Yo, yo, yo on” when listening is ready.')
    startRecognition()
  }, [startRecognition, stopRecognition, stopSpeechOutput])

  const enable = useCallback((): Promise<boolean> => {
    if (enabledRef.current && recognitionReadyRef.current && !pausedRef.current) return Promise.resolve(true)
    return new Promise((resolve) => {
      startupWaiterRef.current = resolve
      if (startupWaitTimerRef.current !== null) window.clearTimeout(startupWaitTimerRef.current)
      startupWaitTimerRef.current = window.setTimeout(() => settleStartup(false), 20_000)
      if (enabledRef.current) resume()
      else toggle()
      if (!enabledRef.current) settleStartup(false)
    })
  }, [resume, settleStartup, toggle])

  const disable = useCallback(() => {
    if (enabledRef.current) toggle()
  }, [toggle])

  const speak = useCallback((text: string, keepAwake = commandModeRef.current, resumeWhenDone = true) => new Promise<void>((resolve) => {
    if (!enabledRef.current || !text.trim()) {
      resolve()
      return
    }
    const hasSelectedElevenLabsVoice = speechProvider === 'elevenlabs' &&
      elevenLabsVoices.some((voice) => voice.id === selectedElevenLabsVoiceId)
    if (!hasSelectedElevenLabsVoice && !('speechSynthesis' in window)) {
      if (resumeWhenDone) resume(keepAwake)
      resolve()
      return
    }
    if (speechProvider === 'elevenlabs' && !hasSelectedElevenLabsVoice) {
      noticeRef.current('No ElevenLabs voice is selected yet. Using the selected device voice while you load or create one in Settings.')
    }
    stopSpeechOutput()
    bargeInPartialGuardRef.current.reset()
    const speechRun = ++speechRunRef.current
    window.speechSynthesis?.resume()
    const spokenText = text.trim()
    let finished = false
    let fallbackTimer: number | null = null
    const finish = (shouldResume = resumeWhenDone) => {
      if (finished) return
      finished = true
      if (fallbackTimer !== null) window.clearTimeout(fallbackTimer)
      const audio = remoteAudioRef.current
      if (audio) {
        audio.onended = null
        audio.onerror = null
        audio.pause()
        audio.src = ''
        remoteAudioRef.current = null
      }
      remoteAbortRef.current?.abort()
      remoteAbortRef.current = null
      if (remoteObjectUrlRef.current) URL.revokeObjectURL(remoteObjectUrlRef.current)
      remoteObjectUrlRef.current = null
      if (finishSpeechRef.current === finish) finishSpeechRef.current = null
      if (speechRun === speechRunRef.current) {
        recentSpeechEchoGuardRef.current.remember(spokenText)
        speakingRef.current = false
        spokenTextRef.current = ''
        if (shouldResume) resume(keepAwake)
      }
      resolve()
    }
    finishSpeechRef.current = finish
    speakingRef.current = true
    spokenTextRef.current = spokenText
    resume(keepAwake)
    setStatus('speaking')
    if (hasSelectedElevenLabsVoice) {
      const controller = new AbortController()
      remoteAbortRef.current = controller
      const useDeviceVoiceFallback = (reason: string) => {
        if (controller.signal.aborted || speechRun !== speechRunRef.current) {
          finish(false)
          return
        }
        noticeRef.current(`${reason} Using the device voice for this reply.`)
        if (!('speechSynthesis' in window)) {
          finish()
          return
        }
        if (fallbackTimer !== null) window.clearTimeout(fallbackTimer)
        const utterance = new SpeechSynthesisUtterance(spokenText)
        utterance.voice = voices.find((voice) => voice.voiceURI === selectedVoiceId) ?? null
        utterance.rate = voiceRate
        utterance.pitch = voicePitch
        utterance.onend = () => finish()
        utterance.onerror = () => finish()
        window.speechSynthesis.cancel()
        window.speechSynthesis.speak(utterance)
        fallbackTimer = window.setTimeout(() => finish(), Math.min(45_000, Math.max(6_000, spokenText.length * 90)))
      }
      void fetch('/api/elevenlabs/speech', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ text: spokenText, voiceId: selectedElevenLabsVoiceId, speed: voiceRate }),
        signal: controller.signal,
        cache: 'no-store',
      }).then(async (response) => {
        if (!response.ok) {
          const payload = await response.json() as { error?: unknown }
          throw new Error(typeof payload.error === 'string' ? payload.error : `ElevenLabs returned ${response.status}.`)
        }
        return response.blob()
      }).then(async (audioBlob) => {
        if (speechRun !== speechRunRef.current || controller.signal.aborted) {
          finish(false)
          return
        }
        const url = URL.createObjectURL(audioBlob)
        remoteObjectUrlRef.current = url
        const audio = new Audio(url)
        remoteAudioRef.current = audio
        audio.onended = () => finish()
        audio.onerror = () => {
          noticeRef.current('Aura could not play the ElevenLabs reply. Check the PC sound output.')
          finish()
        }
        try {
          await audio.play()
        } catch {
          useDeviceVoiceFallback('The browser blocked ElevenLabs audio playback.')
        }
      }).catch((error: unknown) => {
        if (controller.signal.aborted) finish(false)
        else useDeviceVoiceFallback(error instanceof Error ? error.message : 'Aura could not get an ElevenLabs voice reply.')
      })
      fallbackTimer = window.setTimeout(() => {
        if (finished) return
        noticeRef.current('ElevenLabs took too long to finish the voice reply. Aura is listening again.')
        finish()
      }, 90_000)
    } else {
      const utterance = new SpeechSynthesisUtterance(spokenText)
      utterance.voice = voices.find((voice) => voice.voiceURI === selectedVoiceId) ?? null
      utterance.rate = voiceRate
      utterance.pitch = voicePitch
      utterance.onend = () => finish()
      utterance.onerror = (event) => {
        const reason = (event as SpeechSynthesisErrorEvent).error
        if (reason !== 'canceled' && reason !== 'interrupted') {
          noticeRef.current(reason === 'not-allowed'
            ? 'Aura heard you, but Chrome blocked spoken replies. Open Settings, press Preview once, then try again.'
            : 'Aura heard you, but Chrome could not play her voice. Check the PC sound output or choose Browser default voice in Settings.')
        }
        finish()
      }
      window.speechSynthesis.speak(utterance)
      // Some browser speech engines fail to emit `end` when their audio service
      // stalls. Resume recognition anyway so a silent reply cannot strand Aura.
      fallbackTimer = window.setTimeout(() => {
        if (finished) return
        noticeRef.current('Aura’s voice reply did not finish. She is listening again; check the selected voice and PC sound output in Settings.')
        finish()
      }, Math.min(45_000, Math.max(6_000, text.length * 90)))
    }
  }), [resume, selectedVoiceId, selectedElevenLabsVoiceId, elevenLabsVoices, speechProvider, stopSpeechOutput, voices, voicePitch, voiceRate])
  speakRef.current = speak
  useEffect(() => () => {
    enabledRef.current = false
    pausedRef.current = true
    recognitionReadyRef.current = false
    settleStartup(false)
    if (restartTimerRef.current !== null) window.clearTimeout(restartTimerRef.current)
    if (startWatchdogRef.current !== null) window.clearTimeout(startWatchdogRef.current)
    clearPendingCommand()
    try { recognitionRef.current?.abort() } catch { /* Page is closing. */ }
    recognitionRef.current = null
    stopSpeechOutput()
  }, [clearPendingCommand, settleStartup, stopSpeechOutput])

  return {
    active,
    status,
    toggle,
    enable,
    disable,
    pause,
    resume,
    speak,
    voices: voices.map((voice) => ({
      id: voice.voiceURI,
      label: `${voice.name} (${voice.lang})${voice.localService ? ' · on this device' : ' · online'}`,
      local: voice.localService,
      gender: voiceGenderOverrides[`device:${voice.voiceURI}`] ?? classifyVoice(voice.name),
    })) as HandsFreeVoice[],
    voiceGenderOverrides,
    selectedVoiceId,
    selectVoice,
    setVoiceGenderOverride,
    speechProvider,
    selectSpeechProvider,
    elevenLabsVoices: elevenLabsVoices.map((voice) => ({
      ...voice,
      gender: voiceGenderOverrides[`elevenlabs:${voice.id}`] ?? voice.gender,
    })),
    selectedElevenLabsVoiceId,
    selectElevenLabsVoice,
    elevenLabsVoicesBusy,
    elevenLabsVoicesStatus,
    refreshElevenLabsVoices,
    voiceDesignBusy,
    voiceDesignStyle,
    setVoiceDesignStyle: selectVoiceDesignStyle,
    voiceDesignPreviews,
    createAustrianDeepMaleVoice,
    previewVoiceDesign,
    saveVoiceDesign,
    saveSelectedAustrianPreview3,
    selectDeepMaleVoice,
    previewVoice,
    voiceRate,
    voicePitch,
    setSpeechRate,
    setSpeechPitch,
    offlineSpeechEnabled,
    offlineSpeechBusy,
    offlineSpeechStatus,
    prepareOfflineSpeechRecognition,
    useBrowserSpeechRecognition,
  }
}
