import { api } from '../api.js'
import { escapeHtml, providerLabel, toast } from '../ui.js'

function checkRow(label, ok, detail) {
  return `
    <div class="list__row" style="padding:8px 0">
      <span class="dot ${ok ? 'dot--ok' : 'dot--bad'}"></span>
      <div class="list__main">
        <div class="list__title" style="font-weight:500">${escapeHtml(label)}</div>
        <div class="list__sub">${escapeHtml(detail ?? '')}</div>
      </div>
    </div>`
}

export function renderDiagnostics(container, ctx) {
  container.innerHTML = `
    <div class="view-head">
      <div>
        <p class="eyebrow">Diagnostics</p>
        <h1 class="view-title">Connection and service checks</h1>
        <p class="view-sub">Read-only checks. Logs are redacted before they are written, so keys and tokens never appear here.</p>
      </div>
      <div class="row row--wrap">
        <button class="btn btn--primary" id="diag-run" type="button">Run checks</button>
        <button class="btn" id="diag-probe" type="button">Probe speech recognizer</button>
        <button class="btn" id="diag-export" type="button">Export diagnostics</button>
      </div>
    </div>

    <div class="grid grid--2">
      <div class="panel">
        <div class="panel__head"><h2 class="panel__title">Services</h2><span class="small dim" id="diag-checked"></span></div>
        <div id="diag-services"><p class="small muted">Running checks…</p></div>
      </div>
      <div class="panel">
        <div class="panel__head"><h2 class="panel__title">System</h2></div>
        <dl class="kv small" id="diag-system"><dt>Status</dt><dd>Loading…</dd></dl>
      </div>
    </div>

    <div class="panel" style="margin-top:14px">
      <div class="panel__head">
        <h2 class="panel__title">Speech recognizer</h2>
        <span class="small dim">Windows System.Speech</span>
      </div>
      <div id="diag-speech"><p class="small muted">Not probed yet.</p></div>
    </div>

    <div class="panel" style="margin-top:14px">
      <div class="panel__head">
        <h2 class="panel__title">Recent log</h2>
        <div class="row">
          <button class="btn btn--ghost btn--sm" id="diag-open-logs" type="button">Open log folder</button>
          <button class="btn btn--ghost btn--sm" id="diag-refresh" type="button">Refresh</button>
        </div>
      </div>
      <div class="log" id="diag-log">Loading…</div>
    </div>

    <div class="panel" style="margin-top:14px">
      <div class="panel__head"><h2 class="panel__title">Paths</h2></div>
      <dl class="kv small" id="diag-paths"><dt>Data</dt><dd>—</dd></dl>
      <div class="row" style="margin-top:12px">
        <button class="btn btn--sm" id="diag-open-data" type="button">Open data folder</button>
      </div>
    </div>
  `

  const services = container.querySelector('#diag-services')
  const system = container.querySelector('#diag-system')
  const speech = container.querySelector('#diag-speech')
  const log = container.querySelector('#diag-log')
  const paths = container.querySelector('#diag-paths')

  const renderInfo = (info) => {
    const local = info.providers?.local ?? {}
    const cloud = info.providers?.cloud ?? {}
    services.innerHTML = [
      checkRow(
        'Local Ollama',
        local.ok,
        local.ok ? `${local.models?.length ?? 0} model(s) · ${local.latencyMs} ms` : local.detail,
      ),
      checkRow('Cloud route', cloud.ok, cloud.ok ? `${providerLabel(cloud.provider)} · ${cloud.model}` : cloud.detail),
      checkRow('Voice output', info.providers?.voice?.ok, info.providers?.voice?.detail),
      checkRow('Speech recognizer', info.voice?.running, info.voice?.running ? 'Running' : 'Not running'),
      checkRow('Credential encryption', info.secretsAvailable, info.secretsAvailable ? 'Windows DPAPI available' : 'Unavailable'),
    ].join('')

    system.innerHTML = [
      ['Aura', info.version],
      ['CPU', `${info.cpuPercent ?? 0}%`],
      ['Memory free', `${info.system?.freeMemoryGb ?? '—'} GB of ${info.system?.totalMemoryGb ?? '—'} GB`],
      ['Processor', info.system?.cpuModel],
      ['Windows', `${info.system?.osRelease} · ${info.system?.arch}`],
      ['Electron', `${info.system?.electronVersion} · Node ${info.system?.nodeVersion}`],
      ['Uptime', `${info.system?.uptimeHours} h`],
      ['Conversations', info.conversationCount],
    ]
      .map(([key, value]) => `<dt>${escapeHtml(key)}</dt><dd class="mono">${escapeHtml(String(value ?? '—'))}</dd>`)
      .join('')

    paths.innerHTML = [
      ['Data', info.dataDir],
      ['Settings', info.settingsPath],
      ['Log', info.logPath],
    ]
      .map(([key, value]) => `<dt>${escapeHtml(key)}</dt><dd class="mono">${escapeHtml(String(value ?? '—'))}</dd>`)
      .join('')

    const checked = container.querySelector('#diag-checked')
    if (checked) checked.textContent = new Date().toLocaleTimeString()
  }

  const renderLogs = (logs) => {
    const entries = logs?.recent ?? []
    log.innerHTML = entries.length
      ? entries
          .slice()
          .reverse()
          .map(
            (entry) =>
              `<span class="log__time">${escapeHtml(new Date(entry.at).toLocaleTimeString())}</span> <span class="log__level log__level--${escapeHtml(
                entry.level,
              )}">${escapeHtml(entry.level)}</span>${escapeHtml(entry.message)}${entry.detail ? ` <span class="dim">${escapeHtml(entry.detail)}</span>` : ''}`,
          )
          .join('\n')
      : 'No entries yet.'
    log.scrollTop = 0
  }

  const runChecks = async () => {
    const button = container.querySelector('#diag-run')
    button.disabled = true
    button.textContent = 'Checking…'
    try {
      const [info, logs] = await Promise.all([api.diagnostics.info(), api.diagnostics.logs(120)])
      renderInfo(info)
      renderLogs(logs)
    } catch (error) {
      toast(error.message, 'bad')
    } finally {
      button.disabled = false
      button.textContent = 'Run checks'
    }
  }

  container.querySelector('#diag-run').addEventListener('click', runChecks)
  container.querySelector('#diag-refresh').addEventListener('click', async () => {
    try {
      renderLogs(await api.diagnostics.logs(120))
    } catch (error) {
      toast(error.message, 'bad')
    }
  })
  container.querySelector('#diag-probe').addEventListener('click', async (event) => {
    const button = event.currentTarget
    button.disabled = true
    button.textContent = 'Probing…'
    try {
      const result = await api.voice.probe()
      speech.innerHTML = result.ok
        ? result.recognizers
            .map(
              (recognizer) =>
                `<div class="list__row" style="padding:8px 0"><span class="dot dot--ok"></span><div class="list__main"><div class="list__title" style="font-weight:500">${escapeHtml(
                  recognizer.description,
                )}</div><div class="list__sub">${escapeHtml(recognizer.culture)}</div></div></div>`,
            )
            .join('')
        : `<div class="notice notice--warn">${escapeHtml(result.error || 'No recognizer is available.')}</div>`
    } catch (error) {
      speech.innerHTML = `<div class="notice notice--warn">${escapeHtml(error.message)}</div>`
    } finally {
      button.disabled = false
      button.textContent = 'Probe speech recognizer'
    }
  })
  container.querySelector('#diag-export').addEventListener('click', async () => {
    try {
      const result = await api.diagnostics.export()
      toast(`Diagnostics exported to ${result.path}`, 'ok', 6000)
    } catch (error) {
      toast(error.message, 'bad')
    }
  })
  container.querySelector('#diag-open-logs').addEventListener('click', () => api.app.openLogs())
  container.querySelector('#diag-open-data').addEventListener('click', () => api.app.openDataFolder())

  runChecks()
  return null
}
