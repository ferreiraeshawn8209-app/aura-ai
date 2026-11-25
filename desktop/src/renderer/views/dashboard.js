import { api } from '../api.js'
import { escapeHtml, providerLabel, timeAgo, toast } from '../ui.js'

function statusChip(ok, okText, badText) {
  return `<span class="chip ${ok ? 'chip--live' : 'chip--bad'}"><span class="dot ${ok ? 'dot--ok' : 'dot--bad'}"></span>${escapeHtml(
    ok ? okText : badText,
  )}</span>`
}

export function renderDashboard(container, ctx) {
  const { state } = ctx
  let disposed = false

  container.innerHTML = `
    <section class="hero">
      <div>
        <p class="eyebrow" id="hero-eyebrow">Initialising</p>
        <h1 class="hero__title">Aura is <span id="hero-state">standing by</span>.</h1>
        <p class="hero__sub" id="hero-sub">Checking the local model, the cloud route and the voice engine.</p>
      </div>
      <div class="hero__actions">
        <button class="btn btn--primary" id="dash-new" type="button">New conversation</button>
        <button class="btn" id="dash-test" type="button">Test connections</button>
        <button class="btn" id="dash-handsfree" type="button">${state.voice.handsFree ? 'Hands-free on' : 'Hands-free'}</button>
      </div>
    </section>

    <div class="grid grid--4" style="margin-bottom:14px">
      <div class="panel">
        <div class="panel__head"><h2 class="panel__title">Route</h2><span id="dash-route-chip"></span></div>
        <div class="metric"><span class="metric__value" id="dash-route">—</span></div>
        <p class="small muted" id="dash-route-detail">Checking providers…</p>
      </div>
      <div class="panel">
        <div class="panel__head"><h2 class="panel__title">Local model</h2><span id="dash-local-chip"></span></div>
        <div class="metric"><span class="metric__value mono" id="dash-model" style="font-size:15px">—</span></div>
        <p class="small muted" id="dash-local-detail">Checking Ollama…</p>
      </div>
      <div class="panel">
        <div class="panel__head"><h2 class="panel__title">Voice</h2><span id="dash-voice-chip"></span></div>
        <div class="metric"><span class="metric__value" id="dash-voice" style="font-size:17px">—</span></div>
        <p class="small muted" id="dash-voice-detail">Windows speech recognition</p>
      </div>
      <div class="panel">
        <div class="panel__head"><h2 class="panel__title">History</h2></div>
        <div class="metric"><span class="metric__value" id="dash-history">—</span><span class="metric__unit">conversations</span></div>
        <p class="small muted" id="dash-history-detail">Stored on this PC only</p>
      </div>
    </div>

    <div class="grid grid--2">
      <div class="panel">
        <div class="panel__head"><h2 class="panel__title">System</h2><span class="small dim" id="dash-uptime"></span></div>
        <div class="grid grid--2" style="gap:10px">
          <div>
            <p class="small dim" style="margin:0">CPU</p>
            <div class="metric"><span class="metric__value" id="dash-cpu">—</span><span class="metric__unit">%</span></div>
          </div>
          <div>
            <p class="small dim" style="margin:0">Memory free</p>
            <div class="metric"><span class="metric__value" id="dash-memory">—</span><span class="metric__unit">GB</span></div>
          </div>
        </div>
        <div class="divider"></div>
        <dl class="kv small" id="dash-system-kv">
          <dt>Platform</dt><dd>—</dd>
        </dl>
      </div>

      <div class="panel">
        <div class="panel__head"><h2 class="panel__title">Recent activity</h2><button class="btn btn--ghost btn--sm" id="dash-open-logs" type="button">Open diagnostics</button></div>
        <div class="list" id="dash-activity"><p class="small muted">Loading…</p></div>
      </div>
    </div>

    <div class="notice" style="margin-top:14px">
      Destructive, financial and external actions always require your explicit approval. Aura will ask before anything consequential runs.
    </div>
  `

  const setText = (id, value) => {
    const node = container.querySelector(`#${id}`)
    if (node) node.textContent = value
  }
  const setHtml = (id, value) => {
    const node = container.querySelector(`#${id}`)
    if (node) node.innerHTML = value
  }

  async function refresh() {
    let info = null
    let logs = []
    try {
      ;[info, logs] = await Promise.all([api.diagnostics.info(), api.diagnostics.logs(7)])
    } catch (error) {
      toast(`Diagnostics unavailable: ${error.message}`, 'warn')
    }
    if (disposed) return

    const settings = state.settings ?? {}
    const providers = info?.providers ?? {}
    const localOk = Boolean(providers.local?.ok)
    const cloudOk = Boolean(providers.cloud?.ok)

    setText('hero-eyebrow', localOk || cloudOk ? 'System online' : 'Attention needed')
    setText('hero-state', localOk || cloudOk ? 'ready' : 'waiting for a route')
    setText(
      'hero-sub',
      localOk
        ? `Local Ollama is answering at ${settings.ollamaBaseUrl ?? 'the configured address'}${
            cloudOk ? ', with a cloud fallback ready.' : '. No cloud fallback is configured.'
          }`
        : cloudOk
          ? 'Local Ollama is not reachable, so the configured cloud provider will answer.'
          : 'No route is available yet. Start Ollama or add a cloud key in Settings.',
    )

    const routeName =
      settings.providerMode === 'local'
        ? 'Local only'
        : settings.providerMode === 'cloud'
          ? providerLabel(settings.cloudProvider === 'ollama-cloud' ? 'ollama-cloud' : 'openrouter')
          : localOk
            ? 'Local first'
            : cloudOk
              ? 'Cloud fallback'
              : 'Unavailable'
    setText('dash-route', routeName)
    setHtml('dash-route-chip', statusChip(localOk || cloudOk, 'Ready', 'Offline'))
    setText(
      'dash-route-detail',
      settings.providerMode === 'auto'
        ? 'Automatic: Ollama first, cloud when local is unavailable.'
        : settings.providerMode === 'cloud'
          ? 'Cloud only: local Ollama is not used.'
          : 'Local only: Aura never sends this conversation to a hosted model.',
    )

    setText('dash-model', settings.ollamaModel || '—')
    setHtml('dash-local-chip', statusChip(localOk, 'Connected', 'Unreachable'))
    setText(
      'dash-local-detail',
      localOk
        ? `${providers.local.models?.length ?? 0} model(s) listed · ${providers.local.latencyMs ?? 0} ms`
        : providers.local?.detail || 'Start Ollama on this PC.',
    )

    setText('dash-voice', settings.voiceOutput === 'elevenlabs' ? 'ElevenLabs' : settings.voiceOutput === 'off' ? 'Off' : 'Windows voice')
    setHtml(
      'dash-voice-chip',
      `<span class="chip ${state.voice.running ? 'chip--live' : ''}"><span class="dot ${state.voice.running ? 'dot--ok' : ''}"></span>${escapeHtml(
        state.voice.running ? (state.voice.handsFree ? 'Hands-free' : 'Listening') : 'Idle',
      )}</span>`,
    )
    setText('dash-voice-detail', `Wake phrase: “${info?.wakePhrase ?? 'yo, yo, yo'}” · ${state.voice.status}`)

    setText('dash-history', String(info?.conversationCount ?? state.conversations.length ?? 0))
    const newest = state.conversations[0]
    setText('dash-history-detail', newest ? `Last: ${newest.title} · ${timeAgo(newest.updatedAt)}` : 'No conversations yet')

    if (info?.system) {
      setText('dash-cpu', String(info.cpuPercent ?? 0))
      setText('dash-memory', String(info.system.freeMemoryGb ?? '—'))
      setText('dash-uptime', `Up ${info.system.uptimeHours ?? 0} h`)
      setHtml(
        'dash-system-kv',
        [
          ['Platform', `${info.system.platform} ${info.system.arch}`],
          ['Windows', info.system.osRelease],
          ['Processor', `${info.system.cpuModel} (${info.system.cpuCount} cores)`],
          ['Aura', `${info.version} · Electron ${info.system.electronVersion}`],
          ['Data', info.dataDir],
        ]
          .map(([key, value]) => `<dt>${escapeHtml(key)}</dt><dd class="mono">${escapeHtml(String(value ?? '—'))}</dd>`)
          .join(''),
      )
    }

    const activity = logs?.recent?.slice(-7).reverse() ?? []
    const activityNode = container.querySelector('#dash-activity')
    if (activityNode) {
      activityNode.innerHTML = activity.length
        ? activity
            .map(
              (entry) => `
                <div class="list__row" style="padding:8px 0">
                  <span class="dot ${entry.level === 'error' ? 'dot--bad' : entry.level === 'warn' ? 'dot--warn' : 'dot--ok'}"></span>
                  <div class="list__main">
                    <div class="list__title" style="font-weight:400">${escapeHtml(entry.message)}</div>
                    <div class="list__sub">${escapeHtml(new Date(entry.at).toLocaleTimeString())}${entry.detail ? ` · ${escapeHtml(entry.detail)}` : ''}</div>
                  </div>
                </div>`,
            )
            .join('')
        : '<p class="small muted">No activity recorded yet.</p>'
    }
  }

  container.querySelector('#dash-new').addEventListener('click', () => ctx.newConversation())
  container.querySelector('#dash-test').addEventListener('click', async (event) => {
    const button = event.currentTarget
    button.disabled = true
    button.textContent = 'Testing…'
    await refresh()
    button.disabled = false
    button.textContent = 'Test connections'
    toast('Connection checks finished.', 'ok')
  })
  container.querySelector('#dash-handsfree').addEventListener('click', async (event) => {
    await ctx.toggleHandsFree()
    event.currentTarget.textContent = state.voice.handsFree ? 'Hands-free on' : 'Hands-free'
    refresh()
  })
  container.querySelector('#dash-open-logs').addEventListener('click', () => ctx.navigate('diagnostics'))

  refresh()
  const timer = setInterval(() => {
    if (!disposed) refresh()
  }, 60_000)

  return () => {
    disposed = true
    clearInterval(timer)
  }
}
