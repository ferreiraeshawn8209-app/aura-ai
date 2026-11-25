export function escapeHtml(value) {
  return String(value ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;')
}

/**
 * Minimal, safe markdown for chat replies.
 *
 * Everything is HTML-escaped first, so model output can never inject markup; only the small set of
 * formatting below is reintroduced. Links are opened by the main process, never navigated here.
 */
export function renderMarkdown(text) {
  const source = escapeHtml(text)
  const blocks = []
  let working = source.replace(/```([a-z0-9+-]*)\n([\s\S]*?)```/gi, (_match, _language, code) => {
    blocks.push(`<pre><code>${code.replace(/\n$/, '')}</code></pre>`)
    return `\u0000BLOCK${blocks.length - 1}\u0000`
  })

  working = working
    .replace(/`([^`\n]+)`/g, '<code>$1</code>')
    .replace(/\*\*([^*\n]+)\*\*/g, '<strong>$1</strong>')
    .replace(/(^|[\s(])\*([^*\n]+)\*/g, '$1<em>$2</em>')
    .replace(/\[([^\]]+)\]\((https:\/\/[^\s)]+)\)/g, '<a href="$2" data-external="1" rel="noreferrer">$1</a>')
    .replace(/(^|[\s(])(https:\/\/[^\s<)]+)/g, '$1<a href="$2" data-external="1" rel="noreferrer">$2</a>')

  const paragraphs = working.split(/\n{2,}/).map((chunk) => {
    const lines = chunk.split('\n')
    const isList = lines.every((line) => /^\s*[-*]\s+/.test(line)) && lines.length > 0
    if (isList) {
      return `<ul>${lines.map((line) => `<li>${line.replace(/^\s*[-*]\s+/, '')}</li>`).join('')}</ul>`
    }
    return `<p>${lines.join('<br />')}</p>`
  })

  let html = paragraphs.join('')
  html = html.replace(/\u0000BLOCK(\d+)\u0000/g, (_match, index) => blocks[Number(index)] ?? '')
  return html
}

export function el(html) {
  const template = document.createElement('template')
  template.innerHTML = html.trim()
  return template.content.firstElementChild
}

export function toast(message, tone = 'info', timeoutMs = 4200) {
  const root = document.getElementById('toast-root')
  if (!root) return
  const node = el(`<div class="toast toast--${tone}" role="status">${escapeHtml(message)}</div>`)
  root.appendChild(node)
  setTimeout(() => {
    node.style.opacity = '0'
    node.style.transform = 'translateY(6px)'
    node.style.transition = 'opacity 160ms ease, transform 160ms ease'
    setTimeout(() => node.remove(), 180)
  }, timeoutMs)
}

/** A blocking confirmation the owner must answer before a consequential action runs. */
export function confirmDialog({ title, body, confirmLabel = 'Confirm', cancelLabel = 'Cancel', tone = 'danger' }) {
  return new Promise((resolve) => {
    const root = document.getElementById('modal-root')
    const backdrop = el(`
      <div class="modal-backdrop" role="dialog" aria-modal="true">
        <div class="modal">
          <h2>${escapeHtml(title)}</h2>
          <p>${escapeHtml(body)}</p>
          <div class="modal__actions">
            <button class="btn" data-cancel type="button">${escapeHtml(cancelLabel)}</button>
            <button class="btn ${tone === 'danger' ? 'btn--danger' : 'btn--primary'}" data-confirm type="button">${escapeHtml(confirmLabel)}</button>
          </div>
        </div>
      </div>
    `)
    const close = (value) => {
      backdrop.remove()
      document.removeEventListener('keydown', onKey)
      resolve(value)
    }
    const onKey = (event) => {
      if (event.key === 'Escape') close(false)
      if (event.key === 'Enter') close(true)
    }
    backdrop.querySelector('[data-cancel]').addEventListener('click', () => close(false))
    backdrop.querySelector('[data-confirm]').addEventListener('click', () => close(true))
    backdrop.addEventListener('click', (event) => {
      if (event.target === backdrop) close(false)
    })
    document.addEventListener('keydown', onKey)
    root.appendChild(backdrop)
    backdrop.querySelector('[data-confirm]').focus()
  })
}

export function promptDialog({ title, label, value = '', confirmLabel = 'Save' }) {
  return new Promise((resolve) => {
    const root = document.getElementById('modal-root')
    const backdrop = el(`
      <div class="modal-backdrop" role="dialog" aria-modal="true">
        <div class="modal">
          <h2>${escapeHtml(title)}</h2>
          <div class="field">
            <label class="field__label" for="prompt-input">${escapeHtml(label)}</label>
            <input class="input" id="prompt-input" value="${escapeHtml(value)}" />
          </div>
          <div class="modal__actions">
            <button class="btn" data-cancel type="button">Cancel</button>
            <button class="btn btn--primary" data-confirm type="button">${escapeHtml(confirmLabel)}</button>
          </div>
        </div>
      </div>
    `)
    const input = backdrop.querySelector('#prompt-input')
    const close = (result) => {
      backdrop.remove()
      document.removeEventListener('keydown', onKey)
      resolve(result)
    }
    const onKey = (event) => {
      if (event.key === 'Escape') close(null)
      if (event.key === 'Enter' && document.activeElement === input) close(input.value.trim() || null)
    }
    backdrop.querySelector('[data-cancel]').addEventListener('click', () => close(null))
    backdrop.querySelector('[data-confirm]').addEventListener('click', () => close(input.value.trim() || null))
    document.addEventListener('keydown', onKey)
    root.appendChild(backdrop)
    input.focus()
    input.select()
  })
}

export function timeAgo(timestamp) {
  if (!timestamp) return '—'
  const seconds = Math.max(0, Math.round((Date.now() - Number(timestamp)) / 1000))
  if (seconds < 45) return 'just now'
  const minutes = Math.round(seconds / 60)
  if (minutes < 60) return `${minutes}m ago`
  const hours = Math.round(minutes / 60)
  if (hours < 24) return `${hours}h ago`
  const days = Math.round(hours / 24)
  if (days < 7) return `${days}d ago`
  return new Date(Number(timestamp)).toLocaleDateString()
}

export function formatTime(timestamp) {
  return new Date(Number(timestamp) || Date.now()).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })
}

export function formatBytes(bytes) {
  const value = Number(bytes) || 0
  if (value < 1024) return `${value} B`
  if (value < 1024 * 1024) return `${(value / 1024).toFixed(1)} KB`
  return `${(value / 1024 / 1024).toFixed(1)} MB`
}

export function debounce(fn, waitMs = 400) {
  let timer = null
  return (...args) => {
    clearTimeout(timer)
    timer = setTimeout(() => fn(...args), waitMs)
  }
}

export async function copyText(text) {
  try {
    await navigator.clipboard.writeText(text)
    return true
  } catch {
    return false
  }
}

export function providerLabel(provider) {
  switch (provider) {
    case 'ollama':
      return 'Local Ollama'
    case 'openrouter':
      return 'OpenRouter'
    case 'ollama-cloud':
      return 'Ollama Cloud'
    default:
      return provider || 'Unknown'
  }
}
