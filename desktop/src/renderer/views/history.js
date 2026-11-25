import { api } from '../api.js'
import { confirmDialog, debounce, escapeHtml, promptDialog, timeAgo, toast } from '../ui.js'

export function renderHistory(container, ctx) {
  container.innerHTML = `
    <div class="view-head">
      <div>
        <p class="eyebrow">History</p>
        <h1 class="view-title">Conversations on this PC</h1>
        <p class="view-sub">Stored in Aura's own data folder. Nothing is uploaded, and clearing this list never touches your other files.</p>
      </div>
      <button class="btn btn--primary" id="history-new" type="button">New conversation</button>
    </div>
    <div class="field" style="max-width:460px">
      <input class="input" id="history-search" type="search" placeholder="Search titles and messages" aria-label="Search conversations" />
    </div>
    <div class="panel panel--flush" id="history-list">
      <p class="small muted" style="padding:16px">Loading…</p>
    </div>
  `

  const listNode = container.querySelector('#history-list')
  const search = container.querySelector('#history-search')

  const renderList = (items) => {
    if (!items.length) {
      listNode.innerHTML = '<p class="small muted" style="padding:16px">No conversations match yet.</p>'
      return
    }
    listNode.innerHTML = items
      .map(
        (item) => `
          <div class="list__row" data-id="${escapeHtml(item.id)}">
            <div class="list__main">
              <div class="list__title">${escapeHtml(item.title)}</div>
              <div class="list__sub">${escapeHtml(item.preview || 'Empty conversation')}</div>
            </div>
            <span class="small dim mono">${item.messageCount} msg</span>
            <span class="small dim">${timeAgo(item.updatedAt)}</span>
            <button class="btn btn--sm" data-open type="button">Open</button>
            <button class="btn btn--sm" data-rename type="button">Rename</button>
            <button class="btn btn--sm btn--danger" data-delete type="button">Delete</button>
          </div>`,
      )
      .join('')

    listNode.querySelectorAll('[data-open]').forEach((button) => {
      button.addEventListener('click', () => ctx.openConversation(button.closest('[data-id]').dataset.id))
    })
    listNode.querySelectorAll('[data-rename]').forEach((button) => {
      button.addEventListener('click', async () => {
        const row = button.closest('[data-id]')
        const id = row.dataset.id
        const current = row.querySelector('.list__title').textContent
        const title = await promptDialog({ title: 'Rename conversation', label: 'Title', value: current })
        if (!title) return
        try {
          await api.conversations.rename(id, title)
          await ctx.refreshConversations()
          await load()
          toast('Renamed.', 'ok')
        } catch (error) {
          toast(error.message, 'bad')
        }
      })
    })
    listNode.querySelectorAll('[data-delete]').forEach((button) => {
      button.addEventListener('click', async () => {
        const row = button.closest('[data-id]')
        const id = row.dataset.id
        const title = row.querySelector('.list__title').textContent
        const confirmed = await confirmDialog({
          title: 'Delete this conversation?',
          body: `“${title}” will be removed from this PC permanently. This cannot be undone.`,
          confirmLabel: 'Delete conversation',
        })
        if (!confirmed) return
        try {
          await api.conversations.remove(id)
          if (ctx.state.conversationId === id) ctx.state.conversationId = null
          await ctx.refreshConversations()
          await load()
          toast('Conversation deleted.', 'ok')
        } catch (error) {
          toast(error.message, 'bad')
        }
      })
    })
  }

  const load = async () => {
    const query = search.value.trim()
    try {
      const items = query ? await api.conversations.search(query) : await api.conversations.list()
      renderList(items)
    } catch (error) {
      listNode.innerHTML = `<p class="small" style="padding:16px">${escapeHtml(error.message)}</p>`
    }
  }

  search.addEventListener('input', debounce(load, 220))
  container.querySelector('#history-new').addEventListener('click', () => ctx.newConversation())

  load()
  return null
}
