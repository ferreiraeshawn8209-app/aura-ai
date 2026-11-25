import { api } from '../api.js'
import { copyText, el, escapeHtml, formatTime, providerLabel, renderMarkdown, toast } from '../ui.js'

let view = null

function messageHtml(message) {
  const isUser = message.role === 'user'
  const meta = []
  if (message.provider) meta.push(escapeHtml(providerLabel(message.provider)))
  if (message.model) meta.push(`<span class="mono">${escapeHtml(message.model)}</span>`)
  if (message.latencyMs) meta.push(`${(message.latencyMs / 1000).toFixed(1)}s`)
  if (message.at) meta.push(formatTime(message.at))
  return `
    <div class="message message--${isUser ? 'user' : 'assistant'}" data-role="${isUser ? 'user' : 'assistant'}">
      <div class="message__avatar">${isUser ? 'YOU' : 'A'}</div>
      <div class="message__body">
        <div class="message__text">${isUser ? escapeHtml(message.content) : renderMarkdown(message.content)}</div>
        <div class="message__meta">
          <span>${meta.join(' · ')}</span>
          <span class="spacer"></span>
          <span class="message__tools">
            <button class="icon-btn" type="button" data-copy>Copy</button>
            ${isUser ? '' : '<button class="icon-btn" type="button" data-speak>Speak</button>'}
          </span>
        </div>
      </div>
    </div>
  `
}

export function renderChat(container, ctx) {
  const { state } = ctx
  const settings = state.settings
  container.innerHTML = `
    <div class="chat">
      <div class="chat__head">
        <div>
          <p class="eyebrow">Conversation</p>
          <h1 class="chat__title" id="chat-title">${state.conversationId ? 'Loading…' : 'New conversation'}</h1>
        </div>
        <span class="chip" id="chat-route">${state.chat.route ? `${escapeHtml(providerLabel(state.chat.route.provider))} · ${escapeHtml(state.chat.route.model)}` : 'Route decided per turn'}</span>
        <span class="spacer"></span>
        <button class="btn btn--sm" id="chat-handsfree" type="button">${state.voice.handsFree ? 'Hands-free on' : 'Hands-free'}</button>
        <button class="btn btn--sm" id="chat-new" type="button">New</button>
      </div>

      <div class="chat__scroll" id="chat-scroll" aria-live="polite"></div>

      <div class="composer">
        <div class="composer__row">
          <textarea class="textarea" id="chat-input" rows="1" placeholder="Ask Aura anything, or say “yo, yo, yo” with the microphone on." aria-label="Message Aura"></textarea>
          <button class="btn btn--icon" id="chat-mic" type="button" title="Push to talk" aria-label="Push to talk">
            <svg viewBox="0 0 24 24" width="18" height="18" fill="none" stroke="currentColor" stroke-width="1.7"><rect x="9" y="3.5" width="6" height="10.5" rx="3"/><path d="M5.8 11.4a6.2 6.2 0 0 0 12.4 0M12 17.6v3" stroke-linecap="round"/></svg>
          </button>
          <button class="btn btn--primary" id="chat-send" type="button">Send</button>
          <button class="btn btn--danger" id="chat-stop" type="button" hidden>Stop</button>
        </div>
        <div class="composer__hint">
          <span><span class="kbd">Enter</span> to send · <span class="kbd">Shift</span> + <span class="kbd">Enter</span> for a new line</span>
          <span class="spacer"></span>
          <span id="chat-status">${state.chat.streaming ? 'Aura is answering…' : 'Ready'}</span>
        </div>
      </div>
    </div>
  `

  const scroll = container.querySelector('#chat-scroll')
  const input = container.querySelector('#chat-input')
  const sendButton = container.querySelector('#chat-send')
  const stopButton = container.querySelector('#chat-stop')
  const micButton = container.querySelector('#chat-mic')
  const status = container.querySelector('#chat-status')
  const title = container.querySelector('#chat-title')
  const routeChip = container.querySelector('#chat-route')

  const autoScroll = () => {
    const nearBottom = scroll.scrollHeight - scroll.scrollTop - scroll.clientHeight < 120
    if (nearBottom) scroll.scrollTop = scroll.scrollHeight
  }

  const emptyState = () => {
    scroll.innerHTML = `
      <div class="empty">
        <div class="empty__inner">
          <h3>Say it plainly. Aura will handle the rest.</h3>
          <p class="muted">Local Ollama answers first; a configured cloud provider takes over when the local model is unavailable.</p>
          <div class="row row--wrap" style="justify-content:center;margin-top:14px">
            <button class="btn btn--sm" data-suggest="Summarise what you can do on this PC.">What can you do?</button>
            <button class="btn btn--sm" data-suggest="Check the local model and tell me if it is ready.">Check the local model</button>
            <button class="btn btn--sm" data-suggest="Give me a concise plan for today.">Plan my day</button>
          </div>
        </div>
      </div>
    `
    scroll.querySelectorAll('[data-suggest]').forEach((button) => {
      button.addEventListener('click', () => {
        input.value = button.dataset.suggest
        input.focus()
      })
    })
  }

  const appendMessage = (message) => {
    scroll.querySelector('.empty')?.remove()
    const node = el(messageHtml(message))
    node.querySelector('[data-copy]')?.addEventListener('click', async () => {
      const ok = await copyText(message.content)
      toast(ok ? 'Copied.' : 'Could not copy.', ok ? 'ok' : 'warn')
    })
    node.querySelector('[data-speak]')?.addEventListener('click', () => ctx.speak(message.content))
    scroll.appendChild(node)
    autoScroll()
    return node
  }

  const findCard = (callId) =>
    [...scroll.querySelectorAll('[data-tool-call]')].find((card) => card.dataset.toolCall === String(callId ?? ''))

  const decide = (callId, approved) => {
    const card = findCard(callId)
    if (card) {
      card.querySelectorAll('button').forEach((button) => {
        button.disabled = true
      })
      const state = card.querySelector('[data-tool-state]')
      if (state) state.textContent = approved ? 'Approved. Running…' : 'Denied.'
    }
    ctx.approveTool(callId, approved)
  }

  const toolCall = (payload) => {
    scroll.querySelector('.empty')?.remove()
    const host = scroll.querySelector('[data-streaming="true"]') ?? scroll.lastElementChild
    if (!host) return
    const needsApproval = Boolean(payload.risk) && payload.risk !== 'low'
    const card = el(`
      <div class="tool-call" data-tool-call="${escapeHtml(payload.callId ?? '')}" data-pending="${needsApproval ? 'true' : 'false'}">
        <div class="tool-call__head">
          <span class="badge badge--${escapeHtml(payload.risk || 'low')}">${escapeHtml(payload.risk || 'tool')}</span>
          <strong>${escapeHtml(payload.name ?? 'Tool')}</strong>
          <span class="mono small dim">${escapeHtml(payload.toolId ?? '')}</span>
        </div>
        <pre class="tool-call__args">${escapeHtml(JSON.stringify(payload.args ?? {}, null, 2))}</pre>
        <div class="row">
          ${
            needsApproval
              ? '<button class="btn btn--sm btn--primary" data-approve type="button">Approve and run</button><button class="btn btn--sm" data-deny type="button">Deny</button>'
              : ''
          }
          <span class="small dim" data-tool-state>${needsApproval ? 'Waiting for your approval…' : 'Running…'}</span>
        </div>
      </div>
    `)
    card.querySelector('[data-approve]')?.addEventListener('click', () => decide(payload.callId, true))
    card.querySelector('[data-deny]')?.addEventListener('click', () => decide(payload.callId, false))
    const body = host.querySelector('.message__body') ?? host
    // Cards stack above the streamed text, in the order the tools were called.
    body.insertBefore(card, body.querySelector('.message__text') ?? body.querySelector('.message__meta'))
    autoScroll()
  }

  const toolResult = (payload) => {
    const card = findCard(payload.callId)
    if (!card) return
    card.removeAttribute('data-pending')
    card.querySelectorAll('button').forEach((button) => button.remove())
    const state = card.querySelector('[data-tool-state]')
    if (!state) return
    if (payload.status === 'ok') state.textContent = 'Ran.'
    else if (payload.status === 'denied') state.textContent = 'Not approved. Nothing was run.'
    else state.textContent = `Failed: ${payload.error ?? 'unknown error'}`
    if (payload.status !== 'ok') card.classList.add('tool-call--failed')
    autoScroll()
  }

  const settlePending = (message) => {
    scroll.querySelectorAll('[data-tool-call][data-pending="true"]').forEach((card) => {
      card.removeAttribute('data-pending')
      card.querySelectorAll('button').forEach((button) => button.remove())
      const state = card.querySelector('[data-tool-state]')
      if (state) state.textContent = message
    })
  }

  const load = async () => {
    if (!state.conversationId) {
      title.textContent = 'New conversation'
      emptyState()
      return
    }
    try {
      const conversation = await api.conversations.get(state.conversationId)
      title.textContent = conversation.title
      scroll.innerHTML = ''
      if (!conversation.messages.length) emptyState()
      else conversation.messages.forEach(appendMessage)
      scroll.scrollTop = scroll.scrollHeight
    } catch (error) {
      title.textContent = 'Conversation unavailable'
      scroll.innerHTML = `<div class="notice notice--warn">${escapeHtml(error.message)}</div>`
    }
  }

  const setBusy = (busy) => {
    sendButton.hidden = busy
    stopButton.hidden = !busy
    input.disabled = false
    status.textContent = busy ? 'Aura is answering…' : 'Ready'
  }

  const submit = async () => {
    const text = input.value.trim()
    if (!text) return
    input.value = ''
    input.style.height = 'auto'
    await ctx.sendMessage(text)
  }

  sendButton.addEventListener('click', submit)
  stopButton.addEventListener('click', () => ctx.stopStreaming())
  micButton.addEventListener('click', () => {
    if (state.voice.running) ctx.stopVoice()
    else ctx.startVoice({ handsFreeMode: false })
  })
  container.querySelector('#chat-handsfree').addEventListener('click', async () => {
    await ctx.toggleHandsFree()
    const button = container.querySelector('#chat-handsfree')
    if (button) button.textContent = state.voice.handsFree ? 'Hands-free on' : 'Hands-free'
  })
  container.querySelector('#chat-new').addEventListener('click', () => ctx.newConversation())

  input.addEventListener('keydown', (event) => {
    if (event.key === 'Enter' && !event.shiftKey) {
      event.preventDefault()
      submit()
    }
  })
  input.addEventListener('input', () => {
    input.style.height = 'auto'
    input.style.height = `${Math.min(180, input.scrollHeight)}px`
  })

  setBusy(state.chat.streaming)
  load().then(() => {
    if (state.chat.streaming) {
      // Returning to the chat mid-answer: show what has arrived so far.
      chatStarted()
      if (state.chat.buffer) chatDelta(state.chat.buffer)
    }
    input.focus()
  })

  view = {
    appendUser(text) {
      appendMessage({ role: 'user', content: text, at: Date.now() })
    },
    start() {
      scroll.querySelector('.empty')?.remove()
      const node = el(`
        <div class="message message--assistant" data-role="assistant" data-streaming="true">
          <div class="message__avatar">A</div>
          <div class="message__body">
            <div class="message__text" data-stream-text><span class="typing"><span></span><span></span><span></span></span></div>
            <div class="message__meta"><span data-stream-meta>Routing…</span></div>
          </div>
        </div>
      `)
      scroll.appendChild(node)
      autoScroll()
      return node
    },
    delta(text) {
      const target = scroll.querySelector('[data-streaming="true"] [data-stream-text]')
      if (!target) return
      if (target.querySelector('.typing')) target.innerHTML = ''
      target.appendChild(document.createTextNode(text))
      autoScroll()
    },
    route(route) {
      routeChip.textContent = `${providerLabel(route.provider)} · ${route.model}`
      const meta = scroll.querySelector('[data-streaming="true"] [data-stream-meta]')
      if (meta) meta.textContent = `${providerLabel(route.provider)} · ${route.reason ?? route.model}`
    },
    done(payload) {
      settlePending('No decision was needed.')
      const node = scroll.querySelector('[data-streaming="true"]')
      if (node) {
        const textNode = node.querySelector('[data-stream-text]')
        if (payload?.text) textNode.innerHTML = renderMarkdown(payload.text)
        node.removeAttribute('data-streaming')
        const meta = node.querySelector('[data-stream-meta]')
        if (meta) {
          const bits = [providerLabel(payload?.provider), payload?.model, payload?.latencyMs ? `${(payload.latencyMs / 1000).toFixed(1)}s` : '']
          meta.textContent = bits.filter(Boolean).join(' · ')
        }
        const tools = el('<span class="message__tools"><button class="icon-btn" type="button" data-copy>Copy</button><button class="icon-btn" type="button" data-speak>Speak</button></span>')
        tools.querySelector('[data-copy]').addEventListener('click', async () => {
          const ok = await copyText(payload?.text ?? textNode.textContent ?? '')
          toast(ok ? 'Copied.' : 'Could not copy.', ok ? 'ok' : 'warn')
        })
        tools.querySelector('[data-speak]').addEventListener('click', () => ctx.speak(payload?.text ?? textNode.textContent ?? ''))
        node.querySelector('.message__meta')?.appendChild(tools)
      }
      if (payload?.title) title.textContent = payload.title
      setBusy(false)
      autoScroll()
    },
    error(message) {
      settlePending('The reply ended before a decision was made.')
      const node = scroll.querySelector('[data-streaming="true"]')
      if (node) {
        node.removeAttribute('data-streaming')
        node.querySelector('[data-stream-text]').innerHTML = `<span class="muted">${escapeHtml(message)}</span>`
        node.querySelector('[data-stream-meta]').textContent = 'No reply'
      } else {
        scroll.querySelector('.empty')?.remove()
        scroll.appendChild(el(`<div class="notice notice--warn">${escapeHtml(message)}</div>`))
      }
      setBusy(false)
    },
    busy(busy) {
      setBusy(busy)
    },
    toolCall,
    toolResult,
  }

  if (settings?.voiceOutput === 'off') {
    status.textContent = 'Voice output is off'
  }

  return () => {
    view = null
  }
}

export function chatUser(text) {
  view?.appendUser(text)
}

export function chatStarted() {
  view?.start()
}

export function chatDelta(text) {
  view?.delta(text)
}

export function chatRoute(route) {
  view?.route(route)
}

export function chatDone(payload) {
  view?.done(payload)
}

export function chatError(message) {
  view?.error(message)
}

export function chatToolCall(payload) {
  view?.toolCall(payload)
}

export function chatToolResult(payload) {
  view?.toolResult(payload)
}

export function chatReset() {
  view = null
}
