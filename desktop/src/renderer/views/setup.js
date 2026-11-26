import { api } from '../api.js'
import { escapeHtml, toast } from '../ui.js'

const TEST_PHRASE = 'Aura is ready. Say yo, yo, yo when you want me.'

function recognizerLabel(entry) {
  if (typeof entry === 'string') return entry
  return entry?.description || entry?.name || entry?.culture || entry?.id || JSON.stringify(entry)
}

/**
 * First-run checklist.
 *
 * A fresh install can answer nothing until one route works, so this screen checks Ollama and offers
 * to pull the configured model, points at the key fields in Settings, and lets the owner test the
 * recognizer and the voice once. It is shown automatically until it is finished or skipped.
 */
export function renderSetup(container, ctx) {
  let disposed = false
  let status = null
  let pulling = null
  let installingLocal = null

  container.innerHTML = `
    <div class="view-head">
      <div>
        <p class="eyebrow">First run</p>
        <h1 class="view-title">Get Aura ready</h1>
        <p class="view-sub">Aura needs one working route before it can answer. The microphone and voice checks are optional, but worth doing once. Everything stays on this PC.</p>
      </div>
      <button class="btn" id="setup-refresh" type="button">Check again</button>
    </div>

    <div class="grid grid--2">
      <div class="panel">
        <div class="panel__head"><h2 class="panel__title">1 · Local model</h2><span id="setup-local-chip"></span></div>
        <p class="small muted" id="setup-local-detail">Checking Ollama…</p>
        <p class="mono small dim" id="setup-local-address" style="margin:6px 0 0"></p>
        <p class="small dim" id="setup-local-models" style="margin:6px 0 0"></p>
        <div class="row row--wrap" style="margin-top:10px">
          <button class="btn btn--sm btn--primary" id="setup-pull" type="button" hidden>Pull model</button>
          <button class="btn btn--sm" id="setup-stop-pull" type="button" hidden>Stop pull</button>
          <button class="btn btn--sm btn--ghost" id="setup-get-ollama" type="button" hidden>Get Ollama</button>
        </div>
        <div class="progress" id="setup-progress" hidden><span class="progress__bar" id="setup-progress-bar"></span></div>
        <p class="small dim" id="setup-progress-text" style="margin:6px 0 0" hidden></p>
        <p class="field__hint" id="setup-pull-hint" hidden>Pulling downloads the model through Ollama on this PC and stops if you leave this screen.</p>
        <div class="row row--wrap" style="margin-top:10px">
          <button class="btn btn--sm btn--primary" id="setup-install-local" type="button">Install WizardLM on this PC</button>
          <button class="btn btn--sm" id="setup-stop-local-install" type="button" hidden>Stop install</button>
        </div>
        <p class="small dim" id="setup-local-install-text" style="margin:6px 0 0" hidden></p>
      </div>

      <div class="panel">
        <div class="panel__head"><h2 class="panel__title">2 · Cloud key (optional)</h2><span id="setup-cloud-chip"></span></div>
        <p class="small muted" id="setup-cloud-detail">Checking saved credentials…</p>
        <div class="row row--wrap" style="margin-top:10px">
          <button class="btn btn--sm" id="setup-open-settings" type="button">Add a key in Settings → Provider routing</button>
        </div>
        <p class="field__hint">Only needed when you want a hosted fallback. Keys are encrypted with Windows DPAPI and never reach this screen.</p>
      </div>

      <div class="panel">
        <div class="panel__head"><h2 class="panel__title">3 · Microphone</h2><span id="setup-mic-chip"></span></div>
        <p class="small muted" id="setup-mic-detail">Windows speech recognition runs offline. This checks that a recognizer for the chosen language is installed.</p>
        <div class="row row--wrap" style="margin-top:10px">
          <button class="btn btn--sm" id="setup-test-mic" type="button">Test recognizer</button>
        </div>
        <p class="field__hint">The wake phrase stays “yo, yo, yo”. Listening starts with the microphone button.</p>
      </div>

      <div class="panel">
        <div class="panel__head"><h2 class="panel__title">4 · Voice output</h2><span id="setup-voice-chip"></span></div>
        <p class="small muted" id="setup-voice-detail">Checking the voice setting…</p>
        <div class="row row--wrap" style="margin-top:10px">
          <button class="btn btn--sm" id="setup-test-voice" type="button">Play test phrase</button>
          <button class="btn btn--sm btn--ghost" id="setup-voice-settings" type="button">Voice settings</button>
        </div>
        <p class="field__hint" id="setup-voice-hint"></p>
      </div>
    </div>

    <div class="row row--wrap" style="margin-top:16px">
      <button class="btn btn--primary" id="setup-finish" type="button">Finish setup</button>
      <button class="btn btn--ghost" id="setup-skip" type="button">Skip for now</button>
      <span class="small dim" id="setup-summary"></span>
    </div>
  `

  const node = (id) => container.querySelector(`#${id}`)
  const setText = (id, value) => {
    const target = node(id)
    if (target) target.textContent = value
  }
  const setChip = (id, ok, text) => {
    const target = node(id)
    if (!target) return
    target.className = `chip ${ok ? 'chip--live' : 'chip--bad'}`
    target.innerHTML = `<span class="dot ${ok ? 'dot--ok' : 'dot--bad'}"></span>${escapeHtml(text)}`
  }
  const voiceLabel = () => {
    if (!status) return 'the voice engine'
    if (status.voice.output === 'elevenlabs') return 'ElevenLabs'
    if (status.voice.output === 'off') return 'no voice'
    return 'the Windows voice'
  }

  const setProgress = (text) => {
    const bar = node('setup-progress-bar')
    const wrap = node('setup-progress')
    const label = node('setup-progress-text')
    if (wrap) wrap.hidden = false
    if (label) {
      label.hidden = false
      label.textContent = text
    }
    if (bar) bar.style.width = `${pulling?.percent ?? 0}%`
  }

  const hideProgress = () => {
    const wrap = node('setup-progress')
    const label = node('setup-progress-text')
    if (wrap) wrap.hidden = true
    if (label) {
      label.hidden = true
      label.textContent = ''
    }
  }

  const togglePullButtons = () => {
    const pullButton = node('setup-pull')
    const stopButton = node('setup-stop-pull')
    const hint = node('setup-pull-hint')
    const canPull = Boolean(status?.ollama.reachable && !status.ollama.modelReady)
    if (pullButton) pullButton.hidden = !canPull || Boolean(pulling)
    if (stopButton) stopButton.hidden = !pulling
    if (hint) hint.hidden = !canPull && !pulling
  }

  function applyStatus() {
    if (!status) return
    const ollama = status.ollama
    setText('setup-local-address', `Address: ${ollama.address}`)
    setChip(
      'setup-local-chip',
      ollama.modelReady,
      ollama.modelReady ? 'Model ready' : ollama.reachable ? 'Model missing' : 'Not running',
    )
    setText(
      'setup-local-detail',
      ollama.modelReady
        ? `${ollama.model} is installed; Ollama answered in ${ollama.latencyMs} ms.`
        : ollama.reachable
          ? `Ollama is running, but ${ollama.model} is not installed yet. Pull it here, or choose another model in Settings.`
          : `Aura could not reach Ollama at ${ollama.address}. ${ollama.error}`,
    )
    setText(
      'setup-local-models',
      ollama.models.length ? `Installed: ${ollama.models.slice(0, 6).join(', ')}` : '',
    )
    const getOllama = node('setup-get-ollama')
    if (getOllama) getOllama.hidden = ollama.reachable

    setChip('setup-cloud-chip', status.cloud.configured, status.cloud.configured ? 'Key saved' : 'Optional')
    setText(
      'setup-cloud-detail',
      status.cloud.configured
        ? `${status.cloud.provider} is configured${status.cloud.model ? ` with ${status.cloud.model}` : ''}. A hosted fallback is available.`
        : `${status.cloud.detail || 'No cloud key is saved.'} Automatic routing works without one while local Ollama answers.`,
    )

    setChip('setup-voice-chip', status.voice.output !== 'off', status.voice.output === 'off' ? 'Off' : 'Configured')
    setText(
      'setup-voice-detail',
      status.voice.output === 'elevenlabs'
        ? status.voice.elevenLabsConfigured
          ? 'ElevenLabs is selected and its key is saved.'
          : 'ElevenLabs is selected, but no key is saved, so the Windows voice is used instead.'
        : status.voice.output === 'off'
          ? 'Spoken replies are off. Turn them on in Settings if you want Aura to talk.'
          : 'The offline Windows voice is selected.',
    )
    setText(
      'setup-voice-hint',
      status.voice.output === 'off'
        ? 'Enable “Spoken replies” in Settings to hear a test phrase.'
        : 'The test phrase uses the current setting and the current volume.',
    )
    setText(
      'setup-summary',
      status.ready
        ? 'A route is ready — you can start a conversation.'
        : 'No route yet: pull the local model, or add a cloud key in Settings.',
    )
    togglePullButtons()
  }

  async function refresh() {
    try {
      status = await api.setup.status()
    } catch (error) {
      status = null
      if (disposed) return
      setText('setup-local-detail', `The setup check failed: ${error.message}`)
      setChip('setup-local-chip', false, 'Check failed')
      return
    }
    if (disposed) return
    applyStatus()
  }

  async function startPull() {
    if (!status || pulling) return
    const model = status.ollama.model
    if (!model) {
      toast('Choose a local model in Settings first.', 'warn')
      return
    }
    // The scheme is registered secure, so crypto.randomUUID is always available here.
    pulling = { model, requestId: crypto.randomUUID(), percent: 0 }
    setProgress('Starting the pull…')
    togglePullButtons()
    let result
    try {
      result = await api.providers.pullModel(model, pulling.requestId)
    } catch (error) {
      result = { ok: false, error: error.message }
    }
    pulling = null
    if (disposed) return
    togglePullButtons()
    if (result?.ok) {
      hideProgress()
      toast(`${model} is ready.`, 'ok')
      await refresh()
      return
    }
    setProgress(result?.cancelled ? 'Pull stopped.' : result?.error || 'The pull failed.')
    toast(result?.cancelled ? 'Pull stopped.' : result?.error || 'The pull failed.', result?.cancelled ? 'info' : 'bad')
  }

  async function startLocalInstall() {
    if (installingLocal) return
    installingLocal = { requestId: crypto.randomUUID() }
    const textNode = node('setup-local-install-text')
    if (textNode) {
      textNode.hidden = false
      textNode.textContent = 'Starting the install…'
    }
    const startButton = node('setup-install-local')
    const stopButton = node('setup-stop-local-install')
    if (startButton) startButton.hidden = true
    if (stopButton) stopButton.hidden = false
    let result
    try {
      result = await api.providers.installLocalModel(installingLocal.requestId)
    } catch (error) {
      result = { ok: false, error: error.message }
    }
    installingLocal = null
    if (disposed) return
    if (startButton) startButton.hidden = false
    if (stopButton) stopButton.hidden = true
    if (result?.ok) {
      if (textNode) textNode.textContent = `${result.model || 'WizardLM'} is ready.`
      toast('WizardLM is installed.', 'ok')
      await refresh()
      return
    }
    if (textNode) textNode.textContent = result?.cancelled ? 'Install stopped.' : result?.error || 'The install failed.'
    toast(result?.cancelled ? 'Install stopped.' : result?.error || 'The install failed.', result?.cancelled ? 'info' : 'bad')
  }

  async function testRecognizer() {
    const button = node('setup-test-mic')
    if (button) {
      button.disabled = true
      button.textContent = 'Testing…'
    }
    setText('setup-mic-detail', 'Starting the Windows recognizer…')
    try {
      const result = await api.voice.probe()
      if (disposed) return
      if (result?.ok) {
        setChip('setup-mic-chip', true, 'Recognizer found')
        setText(
          'setup-mic-detail',
          `${result.recognizers.length} recognizer(s) available: ${result.recognizers.slice(0, 3).map(recognizerLabel).join(', ')}`,
        )
      } else {
        setChip('setup-mic-chip', false, 'Not available')
        setText('setup-mic-detail', result?.error || 'No Windows speech recognizer is installed for this language.')
      }
    } catch (error) {
      if (!disposed) {
        setChip('setup-mic-chip', false, 'Check failed')
        setText('setup-mic-detail', error.message)
      }
    } finally {
      if (button) {
        button.disabled = false
        button.textContent = 'Test recognizer'
      }
    }
  }

  async function testVoice() {
    if (status?.voice.output === 'off') {
      toast('Spoken replies are off. Enable them in Settings first.', 'warn')
      return
    }
    const button = node('setup-test-voice')
    if (button) {
      button.disabled = true
      button.textContent = 'Playing…'
    }
    setText('setup-voice-detail', 'Sending the test phrase…')
    try {
      await ctx.speak(TEST_PHRASE, { always: true })
      if (!disposed) {
        setText(
          'setup-voice-detail',
          `Test phrase sent to ${voiceLabel()}. If you heard nothing, check the Windows volume or choose another voice in Settings.`,
        )
      }
    } finally {
      if (button) {
        button.disabled = false
        button.textContent = 'Play test phrase'
      }
    }
  }

  async function finish() {
    const result = await ctx.saveSettings({ setupDismissed: true })
    if (result) ctx.navigate('dashboard')
  }

  const unsubscribe = api.providers.onPullProgress((event) => {
    if (!pulling || event.model !== pulling.model) return
    const total = Number(event.total) || 0
    const completed = Number(event.completed) || 0
    if (total > 0) pulling.percent = Math.min(100, Math.round((completed / total) * 100))
    setProgress(`${event.status || 'Working'}${total > 0 ? ` · ${pulling.percent}%` : ''}`)
  })

  const unsubscribeLocal = api.providers.onLocalModelProgress((event) => {
    if (!installingLocal || event.requestId !== installingLocal.requestId) return
    const textNode = node('setup-local-install-text')
    if (!textNode) return
    textNode.hidden = false
    const total = Number(event.total) || 0
    const completed = Number(event.completed) || 0
    const percent = total > 0 ? Math.min(100, Math.round((completed / total) * 100)) : 0
    textNode.textContent = `${event.status || 'Working'}${total > 0 ? ` · ${percent}%` : ''}`
  })

  node('setup-refresh')?.addEventListener('click', async (event) => {
    const button = event.currentTarget
    button.disabled = true
    button.textContent = 'Checking…'
    await refresh()
    if (!disposed) {
      button.disabled = false
      button.textContent = 'Check again'
    }
  })
  node('setup-pull')?.addEventListener('click', startPull)
  node('setup-stop-pull')?.addEventListener('click', async () => {
    if (!pulling) return
    await api.providers.cancelPull(pulling.requestId)
  })
  node('setup-install-local')?.addEventListener('click', startLocalInstall)
  node('setup-stop-local-install')?.addEventListener('click', async () => {
    if (!installingLocal) return
    await api.providers.cancelLocalModelInstall(installingLocal.requestId)
  })
  node('setup-get-ollama')?.addEventListener('click', () =>
    api.app.openExternal('https://ollama.com/download').catch((error) => toast(error.message, 'bad')),
  )
  node('setup-open-settings')?.addEventListener('click', () => ctx.navigate('settings'))
  node('setup-voice-settings')?.addEventListener('click', () => ctx.navigate('settings'))
  node('setup-test-mic')?.addEventListener('click', testRecognizer)
  node('setup-test-voice')?.addEventListener('click', testVoice)
  node('setup-finish')?.addEventListener('click', finish)
  node('setup-skip')?.addEventListener('click', finish)

  refresh()

  return () => {
    disposed = true
    unsubscribe()
    unsubscribeLocal()
    if (pulling) api.providers.cancelPull(pulling.requestId).catch(() => {})
    if (installingLocal) api.providers.cancelLocalModelInstall(installingLocal.requestId).catch(() => {})
  }
}
