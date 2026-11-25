import { api } from '../api.js'
import { debounce, escapeHtml, toast } from '../ui.js'

const CULTURES = ['en-US', 'en-GB', 'en-AU', 'de-DE', 'fr-FR', 'es-ES', 'it-IT', 'nl-NL', 'pt-BR', 'pl-PL']

/** Credential name → the input it is typed into. */
const KEY_INPUTS = {
  'openrouter.apiKey': 'key-openrouter',
  'ollamaCloud.apiKey': 'key-ollama-cloud',
  'elevenlabs.apiKey': 'key-elevenlabs',
}

/** Replaces a select's options, keeping the current choice selected. */
function fillSelect(select, placeholder, items, selected) {
  select.innerHTML =
    `<option value="">${escapeHtml(placeholder)}</option>` +
    items
      .map(
        (item) =>
          `<option value="${escapeHtml(item.value)}" ${item.value === selected ? 'selected' : ''}>${escapeHtml(item.label)}</option>`,
      )
      .join('')
}

function toggleMarkup(id, label, checked, hint) {
  return `
    <label class="switch" for="${id}">
      <input type="checkbox" id="${id}" ${checked ? 'checked' : ''} />
      <span class="switch__track"></span>
      <span>${escapeHtml(label)}</span>
    </label>
    ${hint ? `<p class="field__hint" style="margin:6px 0 0 50px">${escapeHtml(hint)}</p>` : ''}
  `
}

export function renderSettings(container, ctx) {
  const settings = ctx.state.settings
  const secrets = ctx.state.secrets ?? { configured: {} }
  if (!settings) {
    container.innerHTML = '<div class="notice notice--warn">Settings are still loading.</div>'
    return null
  }

  container.innerHTML = `
    <div class="view-head">
      <div>
        <p class="eyebrow">Settings</p>
        <h1 class="view-title">Configuration</h1>
        <p class="view-sub">Everything is stored on this PC. API keys are encrypted with Windows DPAPI and never leave the main process.</p>
      </div>
      <span class="chip ${secrets.available ? 'chip--live' : 'chip--bad'}"><span class="dot ${secrets.available ? 'dot--ok' : 'dot--bad'}"></span>${secrets.available ? 'Credential encryption available' : 'Credential encryption unavailable'}</span>
    </div>

    <div class="grid grid--2">
      <div class="panel">
        <div class="panel__head"><h2 class="panel__title">Provider routing</h2></div>
        <div class="field">
          <label class="field__label" for="set-mode">Mode</label>
          <select class="select" id="set-mode">
            <option value="auto" ${settings.providerMode === 'auto' ? 'selected' : ''}>Automatic — local first, cloud fallback</option>
            <option value="local" ${settings.providerMode === 'local' ? 'selected' : ''}>Local Ollama only</option>
            <option value="cloud" ${settings.providerMode === 'cloud' ? 'selected' : ''}>Cloud only</option>
          </select>
          <p class="field__hint">Automatic never sends a conversation to a hosted model while local Ollama is answering.</p>
        </div>

        <div class="field">
          <label class="field__label" for="set-ollama-url">Ollama address</label>
          <div class="row">
            <input class="input" id="set-ollama-url" value="${escapeHtml(settings.ollamaBaseUrl)}" spellcheck="false" />
            <button class="btn btn--sm" id="set-test-local" type="button">Test</button>
          </div>
        </div>

        <div class="field">
          <label class="field__label" for="set-ollama-model">Local model</label>
          <div class="row">
            <input class="input" id="set-ollama-model" list="ollama-models" value="${escapeHtml(settings.ollamaModel)}" spellcheck="false" />
            <button class="btn btn--sm" id="set-detect-models" type="button">Detect</button>
          </div>
          <datalist id="ollama-models"></datalist>
        </div>

        <div class="divider"></div>

        <div class="field">
          <label class="field__label" for="set-cloud-provider">Cloud provider</label>
          <select class="select" id="set-cloud-provider">
            <option value="openrouter" ${settings.cloudProvider === 'openrouter' ? 'selected' : ''}>OpenRouter (OpenAI-compatible)</option>
            <option value="ollama-cloud" ${settings.cloudProvider === 'ollama-cloud' ? 'selected' : ''}>Ollama Cloud</option>
          </select>
        </div>

        <div class="field" data-cloud="openrouter">
          <label class="field__label" for="set-cloud-model">OpenRouter model</label>
          <div class="row">
            <input class="input" id="set-cloud-model" list="cloud-models" value="${escapeHtml(settings.cloudModel)}" spellcheck="false" />
            <button class="btn btn--sm" id="set-load-cloud" type="button">Load</button>
          </div>
          <datalist id="cloud-models"></datalist>
        </div>

        <div class="field" data-cloud="ollama-cloud">
          <label class="field__label" for="set-cloud-ollama-model">Ollama Cloud model</label>
          <input class="input" id="set-cloud-ollama-model" list="cloud-models" value="${escapeHtml(settings.ollamaCloudModel)}" spellcheck="false" placeholder="Choose a cloud model" />
        </div>

        <div class="field">
          <label class="field__label" for="key-openrouter">OpenRouter API key <span class="badge ${secrets.configured?.openrouter ? 'badge--low' : ''}" data-key-state="openrouter">${secrets.configured?.openrouter ? 'saved' : 'not set'}</span></label>
          <div class="row">
            <input class="input" id="key-openrouter" type="password" placeholder="sk-or-v1-…" autocomplete="off" spellcheck="false" />
            <button class="btn btn--sm" data-save-key="openrouter.apiKey" type="button">Save</button>
            <button class="btn btn--sm btn--ghost" data-clear-key="openrouter.apiKey" type="button">Clear</button>
          </div>
        </div>

        <div class="field">
          <label class="field__label" for="key-ollama-cloud">Ollama Cloud API key <span class="badge ${secrets.configured?.ollamaCloud ? 'badge--low' : ''}" data-key-state="ollamaCloud">${secrets.configured?.ollamaCloud ? 'saved' : 'not set'}</span></label>
          <div class="row">
            <input class="input" id="key-ollama-cloud" type="password" placeholder="Ollama API key" autocomplete="off" spellcheck="false" />
            <button class="btn btn--sm" data-save-key="ollamaCloud.apiKey" type="button">Save</button>
            <button class="btn btn--sm btn--ghost" data-clear-key="ollamaCloud.apiKey" type="button">Clear</button>
          </div>
        </div>
      </div>

      <div class="panel">
        <div class="panel__head"><h2 class="panel__title">Voice</h2></div>

        <div class="field">
          <label class="field__label" for="set-voice-output">Spoken replies</label>
          <select class="select" id="set-voice-output">
            <option value="system" ${settings.voiceOutput === 'system' ? 'selected' : ''}>Windows voice (offline)</option>
            <option value="elevenlabs" ${settings.voiceOutput === 'elevenlabs' ? 'selected' : ''}>ElevenLabs voice</option>
            <option value="off" ${settings.voiceOutput === 'off' ? 'selected' : ''}>Off — text only</option>
          </select>
        </div>

        <div class="field">
          <label class="field__label" for="set-system-voice">Windows voice</label>
          <select class="select" id="set-system-voice">
            <option value="">System default</option>
          </select>
        </div>

        <div class="field">
          <label class="field__label" for="set-rate">Speaking rate <span class="mono dim" id="rate-value">${settings.speechRate.toFixed(2)}</span></label>
          <input class="range" id="set-rate" type="range" min="0.5" max="2" step="0.05" value="${settings.speechRate}" />
        </div>

        <div class="field">
          <label class="field__label" for="set-pitch">Pitch <span class="mono dim" id="pitch-value">${settings.speechPitch.toFixed(2)}</span></label>
          <input class="range" id="set-pitch" type="range" min="0.5" max="2" step="0.05" value="${settings.speechPitch}" />
        </div>

        <div class="divider"></div>

        <div class="field">
          <label class="field__label" for="key-elevenlabs">ElevenLabs API key <span class="badge ${secrets.configured?.elevenlabs ? 'badge--low' : ''}" data-key-state="elevenlabs">${secrets.configured?.elevenlabs ? 'saved' : 'not set'}</span></label>
          <div class="row">
            <input class="input" id="key-elevenlabs" type="password" placeholder="ElevenLabs key" autocomplete="off" spellcheck="false" />
            <button class="btn btn--sm" data-save-key="elevenlabs.apiKey" type="button">Save</button>
            <button class="btn btn--sm btn--ghost" data-clear-key="elevenlabs.apiKey" type="button">Clear</button>
          </div>
        </div>

        <div class="field">
          <label class="field__label" for="set-eleven-voice">ElevenLabs voice</label>
          <div class="row">
            <select class="select" id="set-eleven-voice">
              <option value="">Choose a voice</option>
            </select>
            <button class="btn btn--sm" id="set-load-voices" type="button">Load</button>
          </div>
        </div>

        <div class="field">
          <label class="field__label" for="set-eleven-speed">ElevenLabs speed <span class="mono dim" id="speed-value">${settings.elevenLabsSpeed.toFixed(2)}</span></label>
          <input class="range" id="set-eleven-speed" type="range" min="0.7" max="1.2" step="0.05" value="${settings.elevenLabsSpeed}" />
        </div>

        <div class="divider"></div>

        <div class="field">
          <label class="field__label" for="set-culture">Speech recognizer language</label>
          <select class="select" id="set-culture">
            ${CULTURES.map((culture) => `<option value="${culture}" ${settings.wakeCulture === culture ? 'selected' : ''}>${culture}</option>`).join('')}
          </select>
          <p class="field__hint">Uses the Windows recognizer installed for that language; Aura falls back to the first available one.</p>
        </div>

        <div class="field">
          <label class="field__label" for="set-ack">Spoken acknowledgement</label>
          <div class="row">
            <input class="input" id="set-ack" value="${escapeHtml(settings.acknowledgement)}" maxlength="160" />
            <button class="btn btn--sm btn--ghost" id="set-ack-reset" type="button">Reset</button>
          </div>
          <p class="field__hint">Said after “yo, yo, yo”. The default is “I'll be back”.</p>
        </div>

        <div style="margin-top:14px">
          ${toggleMarkup('set-autospeak', 'Speak every reply', settings.autoSpeak)}
        </div>
        <div style="margin-top:12px">
          ${toggleMarkup('set-handsfree-start', 'Start hands-free with the app', settings.handsFreeOnStart)}
        </div>
      </div>
    </div>

    <div class="grid grid--2" style="margin-top:14px">
      <div class="panel">
        <div class="panel__head"><h2 class="panel__title">Behaviour and background</h2></div>
        <div class="field">
          <label class="field__label" for="set-context">Conversation context <span class="mono dim" id="context-value">${settings.contextMessages}</span> messages</label>
          <input class="range" id="set-context" type="range" min="4" max="60" step="2" value="${settings.contextMessages}" />
          <p class="field__hint">Older messages stay in history but are not sent to the model.</p>
        </div>
        <div style="margin-top:12px">
          ${toggleMarkup('set-tray', 'Keep Aura running in the tray', settings.closeToTray, 'Closing the window hides it; quit from the tray menu.')}
        </div>
        <div style="margin-top:12px">
          ${toggleMarkup('set-login', 'Start Aura when Windows starts', settings.launchAtLogin, 'Starts hidden in the tray.')}
        </div>
        <div class="divider"></div>
        <div class="row row--wrap">
          <button class="btn btn--sm" id="set-open-data" type="button">Open data folder</button>
          <button class="btn btn--sm" id="set-open-logs" type="button">Open logs</button>
        </div>
      </div>

      <div class="panel">
        <div class="panel__head"><h2 class="panel__title">Identity and data</h2></div>
        <div class="field">
          <label class="field__label" for="set-wake">Wake phrase</label>
          <input class="input" id="set-wake" value="yo, yo, yo" disabled />
          <p class="field__hint">The owner's established phrase. It is fixed so the Android app and this desktop app always match.</p>
        </div>
        <dl class="kv small" style="margin-top:14px">
          <dt>Version</dt><dd class="mono">${escapeHtml(ctx.state.info?.version ?? '—')}</dd>
          <dt>Data folder</dt><dd class="mono">${escapeHtml(ctx.state.info?.dataDir ?? '—')}</dd>
          <dt>Settings file</dt><dd class="mono">${escapeHtml(ctx.state.info?.settingsPath ?? '—')}</dd>
          <dt>Credentials</dt><dd>${secrets.names?.length ? `${secrets.names.length} encrypted key(s)` : 'none saved'}</dd>
        </dl>
        <p class="field__hint" style="margin-top:10px">Aura stores conversations, settings and encrypted keys only in its own data folder. It never scans your documents.</p>
      </div>
    </div>
  `

  const save = (patch) => ctx.saveSettings(patch)
  const saveDebounced = debounce(save, 500)

  const bind = (id, event, handler) => {
    const node = container.querySelector(`#${id}`)
    if (node) node.addEventListener(event, handler)
  }

  /* routing */
  bind('set-mode', 'change', (event) => save({ providerMode: event.target.value }))
  bind('set-ollama-url', 'change', (event) => save({ ollamaBaseUrl: event.target.value }))
  bind('set-ollama-url', 'input', (event) => saveDebounced({ ollamaBaseUrl: event.target.value }))
  bind('set-ollama-model', 'change', (event) => save({ ollamaModel: event.target.value }))
  bind('set-cloud-provider', 'change', (event) => {
    save({ cloudProvider: event.target.value })
    applyCloudVisibility(event.target.value)
  })
  bind('set-cloud-model', 'change', (event) => save({ cloudModel: event.target.value }))
  bind('set-cloud-ollama-model', 'change', (event) => save({ ollamaCloudModel: event.target.value }))

  function applyCloudVisibility(provider) {
    container.querySelectorAll('[data-cloud]').forEach((node) => {
      node.style.display = node.dataset.cloud === provider ? '' : 'none'
    })
  }
  applyCloudVisibility(settings.cloudProvider)

  bind('set-test-local', 'click', async (event) => {
    const button = event.currentTarget
    button.disabled = true
    button.textContent = '…'
    try {
      const models = await api.providers.localModels()
      toast(`Ollama answered with ${models.length} model(s).`, 'ok')
    } catch (error) {
      toast(error.message, 'bad')
    } finally {
      button.disabled = false
      button.textContent = 'Test'
    }
  })

  bind('set-detect-models', 'click', async (event) => {
    const button = event.currentTarget
    button.disabled = true
    try {
      const models = await api.providers.localModels()
      const list = container.querySelector('#ollama-models')
      list.innerHTML = models.map((model) => `<option value="${escapeHtml(model)}"></option>`).join('')
      toast(models.length ? `${models.length} model(s) found.` : 'Ollama lists no models yet.', models.length ? 'ok' : 'warn')
    } catch (error) {
      toast(error.message, 'bad')
    } finally {
      button.disabled = false
    }
  })

  bind('set-load-cloud', 'click', async (event) => {
    const button = event.currentTarget
    button.disabled = true
    try {
      const models = await api.providers.cloudModels()
      const list = container.querySelector('#cloud-models')
      list.innerHTML = models.map((model) => `<option value="${escapeHtml(model)}"></option>`).join('')
      toast(models.length ? `${models.length} model(s) found.` : 'No models were returned.', models.length ? 'ok' : 'warn')
    } catch (error) {
      toast(error.message, 'bad')
    } finally {
      button.disabled = false
    }
  })

  /* credentials */
  container.querySelectorAll('[data-save-key]').forEach((button) => {
    button.addEventListener('click', async () => {
      const name = button.dataset.saveKey
      const inputId = KEY_INPUTS[name]
      const input = inputId ? container.querySelector(`#${inputId}`) : null
      const value = input?.value?.trim() ?? ''
      if (!value) {
        toast('Enter the key first.', 'warn')
        return
      }
      button.disabled = true
      try {
        await api.secrets.set(name, value)
        input.value = ''
        await ctx.refreshSecrets()
        refreshKeyBadges()
        toast('Key saved with Windows encryption.', 'ok')
      } catch (error) {
        toast(error.message, 'bad')
      } finally {
        button.disabled = false
      }
    })
  })

  container.querySelectorAll('[data-clear-key]').forEach((button) => {
    button.addEventListener('click', async () => {
      const name = button.dataset.clearKey
      try {
        await api.secrets.clear(name)
        await ctx.refreshSecrets()
        refreshKeyBadges()
        toast('Key removed.', 'ok')
      } catch (error) {
        toast(error.message, 'bad')
      }
    })
  })

  function refreshKeyBadges() {
    const configured = ctx.state.secrets?.configured ?? {}
    container.querySelectorAll('[data-key-state]').forEach((badge) => {
      const key = badge.dataset.keyState
      const saved = Boolean(configured[key])
      badge.textContent = saved ? 'saved' : 'not set'
      badge.classList.toggle('badge--low', saved)
    })
  }

  /* voice */
  bind('set-voice-output', 'change', (event) => save({ voiceOutput: event.target.value }))
  bind('set-system-voice', 'change', (event) => save({ systemVoiceName: event.target.value }))
  bind('set-eleven-voice', 'change', (event) => save({ elevenLabsVoiceId: event.target.value }))
  bind('set-rate', 'input', (event) => {
    container.querySelector('#rate-value').textContent = Number(event.target.value).toFixed(2)
    saveDebounced({ speechRate: Number(event.target.value) })
  })
  bind('set-pitch', 'input', (event) => {
    container.querySelector('#pitch-value').textContent = Number(event.target.value).toFixed(2)
    saveDebounced({ speechPitch: Number(event.target.value) })
  })
  bind('set-eleven-speed', 'input', (event) => {
    container.querySelector('#speed-value').textContent = Number(event.target.value).toFixed(2)
    saveDebounced({ elevenLabsSpeed: Number(event.target.value) })
  })
  bind('set-context', 'input', (event) => {
    container.querySelector('#context-value').textContent = event.target.value
    saveDebounced({ contextMessages: Number(event.target.value) })
  })
  bind('set-culture', 'change', (event) => save({ wakeCulture: event.target.value }))
  bind('set-ack', 'change', (event) => save({ acknowledgement: event.target.value }))
  bind('set-ack-reset', 'click', async () => {
    const input = container.querySelector('#set-ack')
    input.value = "I'll be back"
    await save({ acknowledgement: "I'll be back" })
    toast('Acknowledgement restored.', 'ok')
  })

  bind('set-autospeak', 'change', (event) => save({ autoSpeak: event.target.checked }))
  bind('set-handsfree-start', 'change', (event) => save({ handsFreeOnStart: event.target.checked }))
  bind('set-tray', 'change', (event) => save({ closeToTray: event.target.checked }))
  bind('set-login', 'change', (event) => save({ launchAtLogin: event.target.checked }))

  bind('set-open-data', 'click', () => api.app.openDataFolder().catch((error) => toast(error.message, 'bad')))
  bind('set-open-logs', 'click', () => api.app.openLogs().catch((error) => toast(error.message, 'bad')))

  const voiceSelect = container.querySelector('#set-system-voice')
  const fillSystemVoices = () => {
    if (typeof speechSynthesis === 'undefined') return
    fillSelect(
      voiceSelect,
      'System default',
      speechSynthesis.getVoices().map((voice) => ({ value: voice.name, label: `${voice.name} (${voice.lang})` })),
      ctx.state.settings?.systemVoiceName ?? '',
    )
  }
  fillSystemVoices()
  if (typeof speechSynthesis !== 'undefined') speechSynthesis.onvoiceschanged = fillSystemVoices

  bind('set-load-voices', 'click', async (event) => {
    const button = event.currentTarget
    button.disabled = true
    try {
      const voices = await api.providers.elevenLabsVoices()
      fillSelect(
        container.querySelector('#set-eleven-voice'),
        'Choose a voice',
        voices.map((voice) => ({
          value: voice.id,
          label: voice.category ? `${voice.name} · ${voice.category}` : voice.name,
        })),
        ctx.state.settings?.elevenLabsVoiceId ?? '',
      )
      toast(voices.length ? `${voices.length} voice(s) loaded.` : 'No voices were returned.', voices.length ? 'ok' : 'warn')
    } catch (error) {
      toast(error.message, 'bad')
    } finally {
      button.disabled = false
    }
  })

  return () => {
    if (typeof speechSynthesis !== 'undefined') speechSynthesis.onvoiceschanged = null
  }
}
