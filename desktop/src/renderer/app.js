import { api } from './api.js'
import { escapeHtml, toast, providerLabel } from './ui.js'
import { renderDashboard } from './views/dashboard.js'
import { renderSetup } from './views/setup.js'
import {
  renderChat,
  chatUser,
  chatStarted,
  chatDelta,
  chatRoute,
  chatDone,
  chatError,
  chatReset,
  chatToolCall,
  chatToolResult,
} from './views/chat.js'
import { renderHistory } from './views/history.js'
import { renderTools } from './views/tools.js'
import { renderSettings } from './views/settings.js'
import { renderDiagnostics } from './views/diagnostics.js'

const state = {
  settings: null,
  info: null,
  secrets: null,
  conversations: [],
  view: 'dashboard',
  conversationId: null,
  chat: { streaming: false, requestId: null, route: null, buffer: '' },
  voice: { running: false, handsFree: false, status: 'Voice off', state: 'sleeping', speaking: false },
}

const ROUTES = {
  setup: renderSetup,
  dashboard: renderDashboard,
  chat: renderChat,
  history: renderHistory,
  tools: renderTools,
  settings: renderSettings,
  diagnostics: renderDiagnostics,
}

let cleanup = null
let voiceUnsubscribe = null
let chatUnsubscribe = null
let speaking = false
let audioPlayer = null

const ctx = {
  state,
  navigate,
  refreshConversations,
  openConversation,
  newConversation,
  sendMessage,
  stopStreaming,
  approveTool,
  speak,
  startVoice,
  stopVoice,
  toggleHandsFree,
  saveSettings,
  refreshSecrets,
}

/* ---------------------------------------------------------------- boot ------ */

async function boot() {
  if (!api.available) {
    document.getElementById('workspace').innerHTML =
      '<div class="empty"><div class="empty__inner"><h3>Aura cannot reach its desktop bridge</h3><p>Start the app with <span class="mono">npm start</span> inside the desktop folder.</p></div></div>'
    return
  }

  try {
    const [settings, info, secrets, conversations] = await Promise.all([
      api.settings.get(),
      api.app.info(),
      api.secrets.status(),
      api.conversations.list(),
    ])
    Object.assign(state, { settings, info, secrets, conversations })
  } catch (error) {
    toast(`Aura could not load its settings: ${error.message}`, 'bad', 9000)
  }

  document.querySelectorAll('[data-nav]').forEach((button) => {
    button.addEventListener('click', () => navigate(button.dataset.nav))
  })

  document.getElementById('mic-button').addEventListener('click', () => {
    if (state.voice.running) stopVoice()
    else startVoice({ handsFreeMode: false })
  })

  chatUnsubscribe = api.chat.onEvent(handleChatEvent)
  voiceUnsubscribe = api.voice.onEvent(handleVoiceEvent)
  api.settings.onChanged((settings) => {
    state.settings = settings
    updateStatusBar()
  })
  api.events.onTrayAction(({ action }) => {
    if (action === 'new-conversation') newConversation()
    if (action === 'open-diagnostics') navigate('diagnostics')
  })

  window.addEventListener('beforeunload', () => {
    chatUnsubscribe?.()
    voiceUnsubscribe?.()
  })

  // A fresh install has no working route yet, so the checklist comes first until it is dismissed.
  navigate(state.settings?.setupDismissed === false ? 'setup' : 'dashboard')
  updateStatusBar()
  setInterval(updateStatusBar, 15_000)

  if (state.settings?.handsFreeOnStart) {
    setTimeout(() => startVoice({ handsFreeMode: true }), 900)
  }
}

/* ------------------------------------------------------------- routing ------ */

function navigate(view) {
  if (!ROUTES[view]) return
  cleanup?.()
  cleanup = null
  chatReset()
  state.view = view
  const container = document.getElementById('workspace')
  container.dataset.view = view
  container.innerHTML = ''
  container.scrollTop = 0
  document.querySelectorAll('[data-nav]').forEach((button) => {
    button.classList.toggle('is-active', button.dataset.nav === view)
    button.setAttribute('aria-current', button.dataset.nav === view ? 'page' : 'false')
  })
  try {
    cleanup = ROUTES[view](container, ctx) ?? null
  } catch (error) {
    container.innerHTML = `<div class="notice notice--warn">This screen failed to render: ${escapeHtml(error.message)}</div>`
  }
  updateStatusBar()
}

/* --------------------------------------------------------------- chat ------- */

async function refreshConversations() {
  try {
    state.conversations = await api.conversations.list()
  } catch {
    state.conversations = []
  }
  return state.conversations
}

function resetChat() {
  state.chat = { streaming: false, requestId: null, route: null, buffer: '' }
}

function newConversation() {
  state.conversationId = null
  resetChat()
  navigate('chat')
}

function openConversation(id) {
  state.conversationId = id
  navigate('chat')
}

async function sendMessage(text) {
  const message = String(text ?? '').trim()
  if (!message) return
  if (state.chat.streaming) {
    toast('Aura is still answering. Stop the current reply first.', 'warn')
    return
  }
  if (state.view !== 'chat') navigate('chat')
  chatUser(message)
  resetChat()
  state.chat.streaming = true
  updateBusyUi()

  let result
  try {
    result = await api.chat.send({ conversationId: state.conversationId, text: message })
  } catch (error) {
    result = { ok: false, error: error.message }
  }

  state.chat.streaming = false
  updateBusyUi()

  if (!result?.ok) {
    // A request that reached the provider already reported itself through a chat:event, so only
    // rejections decided before streaming (empty message, full conversation) are shown here.
    if (!result?.requestId) chatError(result?.error || 'The request failed.')
    return
  }

  state.conversationId = result.conversationId
  state.chat.route = { provider: result.provider, model: result.model, fellBack: result.fellBack }
  await refreshConversations()
  updateStatusBar()
  if (state.settings?.autoSpeak && result.text) speak(result.text)
}

async function stopStreaming() {
  const requestId = state.chat.requestId
  if (!state.chat.streaming || !requestId) return
  // The cancelled event closes the reply; nothing is drawn here so "Stopped." appears once.
  await api.chat.stop(requestId)
}

async function approveTool(callId, approved) {
  const requestId = state.chat.requestId
  if (!requestId) return
  try {
    const result = await api.chat.approveTool(requestId, callId, approved)
    if (result?.accepted === false) toast('That approval is no longer pending.', 'warn')
  } catch (error) {
    toast(`The approval could not be sent: ${error.message}`, 'bad')
  }
}

function handleChatEvent(event) {
  if (!event) return
  switch (event.type) {
    case 'start':
      state.chat.requestId = event.requestId
      state.chat.streaming = true
      state.chat.buffer = ''
      chatStarted()
      updateBusyUi()
      break
    case 'delta':
      state.chat.buffer += event.text ?? ''
      chatDelta(event.text ?? '')
      break
    case 'route':
      state.chat.route = { provider: event.provider, model: event.model, reason: event.reason }
      chatRoute(event)
      updateStatusBar()
      break
    case 'tool':
      if (event.phase === 'call') chatToolCall(event)
      else if (event.phase === 'result') chatToolResult(event)
      break
    case 'done':
      state.chat.streaming = false
      chatDone(event)
      updateBusyUi()
      updateStatusBar()
      break
    case 'error':
    case 'cancelled':
      state.chat.streaming = false
      chatError(event.message ?? 'The request failed.')
      updateBusyUi()
      break
    default:
      break
  }
}

function updateBusyUi() {
  const mic = document.getElementById('mic-button')
  if (mic) mic.classList.toggle('is-listening', state.voice.running)
  document.body.dataset.streaming = state.chat.streaming ? 'true' : 'false'
}

/* -------------------------------------------------------------- voice ------- */

function setVoiceStatus(text, mode = 'idle') {
  state.voice.status = text
  state.voice.state = mode
  const label = document.getElementById('mic-label')
  if (label) label.textContent = mode === 'listening' ? 'Listening' : mode === 'speaking' ? 'Speaking' : 'Voice'
  const mic = document.getElementById('mic-button')
  if (mic) {
    mic.classList.toggle('is-listening', mode === 'listening' || mode === 'awake')
    mic.classList.toggle('is-speaking', mode === 'speaking')
    mic.setAttribute('aria-pressed', mode === 'listening' || mode === 'awake' ? 'true' : 'false')
    mic.setAttribute('aria-label', state.voice.running ? 'Stop listening' : 'Start listening')
  }
  updateStatusBar()
}

async function startVoice({ handsFreeMode = false } = {}) {
  if (!state.settings) return
  if (state.voice.running) {
    if (handsFreeMode && !state.voice.handsFree) {
      state.voice.handsFree = true
      setVoiceStatus('Ready — say “yo, yo, yo”', 'sleeping')
    }
    return
  }
  state.voice.handsFree = handsFreeMode
  setVoiceStatus('Starting microphone…', 'starting')
  let result
  try {
    result = await api.voice.start(state.settings.wakeCulture)
  } catch (error) {
    result = { started: false, error: error.message }
  }
  if (!result?.started) {
    setVoiceStatus('Microphone unavailable', 'idle')
    toast(result?.error || 'The Windows speech recognizer could not start.', 'bad', 9000)
    return
  }
  state.voice.running = true
  updateBusyUi()
}

async function stopVoice() {
  if (!state.voice.running) return
  state.voice.running = false
  state.voice.handsFree = false
  try {
    await api.voice.stop()
  } catch {
    // The process is already gone.
  }
  setVoiceStatus('Voice off', 'idle')
  updateBusyUi()
}

async function toggleHandsFree() {
  if (state.voice.running && state.voice.handsFree) {
    await stopVoice()
    toast('Hands-free is off.', 'info')
    return
  }
  await startVoice({ handsFreeMode: true })
  if (state.voice.running) toast('Hands-free is on. Say “yo, yo, yo”.', 'ok')
}

function handleVoiceEvent(event) {
  if (!event) return
  switch (event.type) {
    case 'ready':
      setVoiceStatus(state.voice.handsFree ? 'Ready — say “yo, yo, yo”' : 'Listening', state.voice.handsFree ? 'sleeping' : 'listening')
      if (!state.voice.handsFree) toast(`Listening with the Windows voice recognizer (${event.culture}).`, 'ok')
      break
    case 'silence':
      if (state.voice.handsFree && state.voice.state !== 'awake') {
        setVoiceStatus('Ready — say “yo, yo, yo”', 'sleeping')
      }
      break
    case 'final':
      handleSpokenFinal(event)
      break
    case 'error':
      setVoiceStatus('Microphone problem', 'idle')
      toast(event.message || 'Speech recognition reported a problem.', 'bad', 9000)
      stopVoice()
      break
    case 'stopped':
      if (state.voice.running) {
        state.voice.running = false
        setVoiceStatus('Voice off', 'idle')
        updateBusyUi()
      }
      break
    default:
      break
  }
}

async function handleSpokenFinal(event) {
  const decision = event.decision ?? { action: 'ignore', command: '', reply: '' }
  const heard = String(event.text ?? '').trim()
  if (!heard) return

  if (state.chat.streaming && decision.action === 'command') {
    if (/^(stop|cancel|never mind|stand down)\b/i.test(decision.command)) await stopStreaming()
    return
  }

  switch (decision.action) {
    case 'wake':
      setVoiceStatus('Awake', 'awake')
      await speak(decision.reply || state.settings.acknowledgement, { always: true })
      break
    case 'wake-command':
      setVoiceStatus('Awake', 'awake')
      await speak(decision.reply || state.settings.acknowledgement, { always: true })
      await sendMessage(decision.command)
      break
    case 'command':
      setVoiceStatus('Listening', 'listening')
      await sendMessage(decision.command)
      break
    case 'sleep':
      setVoiceStatus('Standing down', 'sleeping')
      await speak('Standing down.', { always: true })
      await stopVoice()
      toast('Aura is asleep. Press the microphone to wake it again.', 'info')
      break
    default:
      if (state.voice.handsFree) setVoiceStatus('Ready — say “yo, yo, yo”', 'sleeping')
      break
  }
}

/* ---------------------------------------------------------------- tts ------- */

function pickSystemVoice() {
  if (typeof speechSynthesis === 'undefined') return null
  const voices = speechSynthesis.getVoices()
  if (!voices.length) return null
  const wanted = state.settings?.systemVoiceName
  if (wanted) {
    const match = voices.find((voice) => voice.name === wanted)
    if (match) return match
  }
  return voices.find((voice) => /en-GB/i.test(voice.lang)) ?? voices.find((voice) => /^en/i.test(voice.lang)) ?? voices[0]
}

function speakSystem(text) {
  return new Promise((resolve) => {
    if (typeof speechSynthesis === 'undefined') {
      resolve(false)
      return
    }
    const utterance = new SpeechSynthesisUtterance(text)
    const voice = pickSystemVoice()
    if (voice) utterance.voice = voice
    utterance.rate = Number(state.settings?.speechRate) || 1
    utterance.pitch = Number(state.settings?.speechPitch) || 1
    let settled = false
    const finish = () => {
      if (settled) return
      settled = true
      resolve(true)
    }
    utterance.onend = finish
    utterance.onerror = finish
    try {
      speechSynthesis.cancel()
      speechSynthesis.speak(utterance)
      setTimeout(finish, Math.min(60_000, 1500 + text.length * 120))
    } catch {
      finish()
    }
  })
}

function playAudio({ mime, base64 }) {
  return new Promise((resolve) => {
    try {
      const bytes = Uint8Array.from(atob(base64), (character) => character.charCodeAt(0))
      const blob = new Blob([bytes], { type: mime || 'audio/mpeg' })
      const url = URL.createObjectURL(blob)
      audioPlayer = new Audio(url)
      let settled = false
      const finish = () => {
        if (settled) return
        settled = true
        URL.revokeObjectURL(url)
        audioPlayer = null
        resolve(true)
      }
      audioPlayer.onended = finish
      audioPlayer.onerror = finish
      audioPlayer.play().catch(finish)
    } catch {
      resolve(false)
    }
  })
}

/**
 * Speaks a reply. While Aura talks, the recognizer is stopped so its own voice cannot be mistaken
 * for the owner's; hands-free listening resumes afterwards.
 */
async function speak(text, { always = false } = {}) {
  const value = String(text ?? '').trim()
  if (!value) return
  if (!always && state.settings?.autoSpeak === false) return
  if (state.settings?.voiceOutput === 'off') return
  if (speaking) return
  speaking = true
  const resumeListening = state.voice.running
  if (resumeListening) {
    try {
      await api.voice.stop()
    } catch {
      // Ignore: the bridge may already be gone.
    }
    state.voice.running = false
  }
  setVoiceStatus('Speaking', 'speaking')
  try {
    const result = await api.tts.speak(value.slice(0, 5000))
    if (result?.kind === 'audio') await playAudio(result)
    else if (result?.kind === 'system') await speakSystem(value)
    if (result?.fallbackReason) toast(result.fallbackReason, 'warn', 6000)
  } catch (error) {
    toast(`Voice output failed: ${error.message}`, 'bad')
  } finally {
    speaking = false
    if (resumeListening) {
      await startVoice({ handsFreeMode: state.voice.handsFree })
    } else {
      setVoiceStatus(state.voice.handsFree ? 'Ready — say “yo, yo, yo”' : 'Voice off', state.voice.handsFree ? 'sleeping' : 'idle')
    }
  }
}

/* ------------------------------------------------------------ settings ------ */

async function saveSettings(patch) {
  try {
    const result = await api.settings.update(patch)
    state.settings = result.settings
    if (Array.isArray(result.errors) && result.errors.length) {
      toast(result.errors[0], 'warn', 7000)
    }
    updateStatusBar()
    return result
  } catch (error) {
    toast(`Settings were not saved: ${error.message}`, 'bad')
    return null
  }
}

async function refreshSecrets() {
  state.secrets = await api.secrets.status()
  return state.secrets
}

/* -------------------------------------------------------------- status ------ */

function updateStatusBar() {
  const settings = state.settings
  const route = document.getElementById('status-route')
  const model = document.getElementById('status-model')
  const voice = document.getElementById('status-voice')
  const clock = document.getElementById('status-clock')
  const centre = document.getElementById('titlebar-centre')

  if (route) {
    const provider = state.chat.route?.provider
    route.textContent = provider
      ? `Route: ${providerLabel(provider)}${state.chat.route.fellBack ? ' (fallback)' : ''}`
      : `Route: ${settings?.providerMode ?? 'auto'}`
  }
  if (model) {
    const active = state.chat.route?.model
    const configured = settings?.providerMode === 'cloud' ? settings?.cloudModel : settings?.ollamaModel
    model.textContent = `Model: ${active || configured || '—'}`
  }
  if (voice) voice.textContent = `Voice: ${state.voice.status.toLowerCase()}`
  if (clock) clock.textContent = new Date().toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })

  if (centre) {
    const chips = []
    chips.push(
      `<span class="chip ${settings?.providerMode === 'auto' ? 'chip--live' : ''}">${escapeHtml(
        settings?.providerMode === 'auto' ? 'AUTO ROUTING' : settings?.providerMode === 'local' ? 'LOCAL ONLY' : 'CLOUD',
      )}</span>`,
    )
    if (state.chat.streaming) chips.push('<span class="chip chip--live"><span class="dot dot--live"></span>Answering</span>')
    if (state.voice.running) {
      chips.push(
        `<span class="chip ${state.voice.handsFree ? 'chip--live' : ''}"><span class="dot ${
          state.voice.state === 'speaking' ? 'dot--warn' : 'dot--ok'
        }"></span>${escapeHtml(state.voice.handsFree ? 'Hands-free' : 'Microphone')}</span>`,
      )
    }
    centre.innerHTML = chips.join('')
  }
}

/* ---------------------------------------------------------------- start ----- */

document.addEventListener('click', (event) => {
  const link = event.target.closest?.('[data-external]')
  if (!link) return
  event.preventDefault()
  const href = link.getAttribute('href')
  if (href) api.app.openExternal(href).catch(() => toast('That link could not be opened.', 'warn'))
})

document.addEventListener('keydown', (event) => {
  if (event.key === 'Escape' && state.chat.streaming) stopStreaming()
})

boot()
