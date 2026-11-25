import { api } from '../api.js'
import { confirmDialog, escapeHtml, toast } from '../ui.js'

const RISK_COPY = {
  low: 'Read-only local action. No approval needed.',
  confirm: 'Needs your approval each time.',
  destructive: 'Destructive. Needs your approval and cannot be undone.',
  financial: 'Moves money. Requires explicit approval.',
  external: 'Sends something outside this PC. Requires explicit approval.',
}

export function renderTools(container, ctx) {
  container.innerHTML = `
    <div class="view-head">
      <div>
        <p class="eyebrow">Tools</p>
        <h1 class="view-title">Actions Aura can take</h1>
        <p class="view-sub">Every tool is explicit. Read-only local tools run directly; anything that writes, deletes, spends or sends asks you first.</p>
      </div>
      <button class="btn" id="tools-refresh" type="button">Refresh</button>
    </div>
    <div class="notice" style="margin-bottom:16px">
      Aura has no generic shell, no credential access and no unrestricted file access. Tools are fixed in code and each one states its risk.
    </div>
    <div class="grid grid--2" id="tools-grid"><p class="small muted">Loading…</p></div>
  `

  const grid = container.querySelector('#tools-grid')

  const render = (tools) => {
    if (!tools.length) {
      grid.innerHTML = '<p class="small muted">No tools are registered.</p>'
      return
    }
    grid.innerHTML = tools
      .map(
        (tool) => `
          <div class="panel" data-tool="${escapeHtml(tool.id)}">
            <div class="panel__head">
              <h2 class="panel__title" style="letter-spacing:0.02em;text-transform:none;font-size:14px;color:var(--text)">${escapeHtml(tool.name)}</h2>
              <span class="badge badge--${escapeHtml(tool.risk)}">${escapeHtml(tool.risk)}</span>
            </div>
            <p class="small muted" style="margin:0 0 10px">${escapeHtml(tool.description)}</p>
            <p class="small dim" style="margin:0 0 10px">${escapeHtml(RISK_COPY[tool.risk] ?? '')}</p>
            <div class="mono small dim" style="margin-bottom:10px">${escapeHtml(tool.id)}</div>
            ${(tool.params ?? [])
              .map(
                (param) => `
                  <div class="field">
                    <label class="field__label" for="param-${escapeHtml(tool.id)}-${escapeHtml(param.name)}">${escapeHtml(param.name)}</label>
                    <input class="input" id="param-${escapeHtml(tool.id)}-${escapeHtml(param.name)}" data-param="${escapeHtml(param.name)}" placeholder="${escapeHtml(param.name)}" />
                  </div>`,
              )
              .join('')}
            <div class="row">
              <button class="btn btn--sm ${tool.requiresConfirmation ? '' : 'btn--primary'}" data-run type="button">${tool.requiresConfirmation ? 'Review and run' : 'Run'}</button>
              <span class="small dim" data-state></span>
            </div>
            <pre class="log" data-output hidden style="margin-top:10px;max-height:180px"></pre>
          </div>`,
      )
      .join('')

    grid.querySelectorAll('[data-tool]').forEach((card) => {
      const id = card.dataset.tool
      const tool = tools.find((item) => item.id === id)
      const runButton = card.querySelector('[data-run]')
      const stateLabel = card.querySelector('[data-state]')
      const output = card.querySelector('[data-output]')

      runButton.addEventListener('click', async () => {
        const args = {}
        card.querySelectorAll('[data-param]').forEach((input) => {
          args[input.dataset.param] = input.value
        })
        if (tool.requiresConfirmation) {
          const confirmed = await confirmDialog({
            title: `Run “${tool.name}”?`,
            body: `${RISK_COPY[tool.risk] ?? ''}\n\nTool: ${tool.id}\n${
              Object.keys(args).length ? `Input: ${JSON.stringify(args, null, 2)}` : 'This tool takes no input.'
            }`,
            confirmLabel: 'Approve and run',
            tone: tool.risk === 'destructive' ? 'danger' : 'primary',
          })
          if (!confirmed) {
            stateLabel.textContent = 'Cancelled'
            return
          }
        }
        runButton.disabled = true
        stateLabel.textContent = 'Running…'
        try {
          const result = await api.tools.run(id, args, tool.requiresConfirmation)
          output.hidden = false
          output.textContent = JSON.stringify(result, null, 2)
          stateLabel.textContent = result.ok ? 'Done' : result.error
          toast(result.ok ? `${tool.name} finished.` : result.error, result.ok ? 'ok' : 'bad')
        } catch (error) {
          output.hidden = false
          output.textContent = error.message
          stateLabel.textContent = 'Failed'
          toast(error.message, 'bad')
        } finally {
          runButton.disabled = false
        }
      })
    })
  }

  const load = async () => {
    try {
      const tools = await api.tools.list()
      ctx.state.tools = tools
      render(tools)
    } catch (error) {
      grid.innerHTML = `<p class="small">${escapeHtml(error.message)}</p>`
    }
  }

  container.querySelector('#tools-refresh').addEventListener('click', load)
  load()
  return null
}
