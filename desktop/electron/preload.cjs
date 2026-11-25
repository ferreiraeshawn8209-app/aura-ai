'use strict'

const { contextBridge, ipcRenderer } = require('electron')

const invoke = (channel, payload) => ipcRenderer.invoke(channel, payload)

function subscribe(channel) {
  return (handler) => {
    if (typeof handler !== 'function') return () => {}
    const listener = (_event, payload) => handler(payload)
    ipcRenderer.on(channel, listener)
    return () => ipcRenderer.removeListener(channel, listener)
  }
}

/**
 * The only surface the UI can reach. There is no `require`, no filesystem and no shell here: every
 * operation is an explicit, validated main-process call, and secrets never come back across it.
 */
contextBridge.exposeInMainWorld('aura', {
  app: {
    info: () => invoke('app:info'),
    openDataFolder: () => invoke('app:openDataFolder'),
    openLogs: () => invoke('app:openLogs'),
    openExternal: (url) => invoke('app:openExternal', url),
    hide: () => invoke('app:hide'),
    quit: () => invoke('app:quit'),
  },
  settings: {
    get: () => invoke('settings:get'),
    update: (patch) => invoke('settings:update', patch),
    onChanged: subscribe('settings:changed'),
  },
  secrets: {
    status: () => invoke('secrets:status'),
    set: (name, value) => invoke('secrets:set', { name, value }),
    clear: (name) => invoke('secrets:clear', name),
  },
  providers: {
    test: () => invoke('providers:test'),
    localModels: () => invoke('providers:localModels'),
    cloudModels: () => invoke('providers:cloudModels'),
    elevenLabsVoices: () => invoke('providers:elevenLabsVoices'),
  },
  chat: {
    send: (payload) => invoke('chat:send', payload),
    stop: (requestId) => invoke('chat:stop', requestId),
    onEvent: subscribe('chat:event'),
  },
  conversations: {
    list: () => invoke('conversations:list'),
    get: (id) => invoke('conversations:get', id),
    create: () => invoke('conversations:create'),
    rename: (id, title) => invoke('conversations:rename', { id, title }),
    remove: (id) => invoke('conversations:delete', { id, confirmed: true }),
    search: (query) => invoke('conversations:search', query),
  },
  voice: {
    probe: () => invoke('voice:probe'),
    start: (culture) => invoke('voice:start', { culture }),
    stop: () => invoke('voice:stop'),
    status: () => invoke('voice:status'),
    onEvent: subscribe('voice:event'),
  },
  tts: {
    speak: (text) => invoke('tts:speak', { text }),
  },
  tools: {
    list: () => invoke('tools:list'),
    run: (id, args, confirmed = false) => invoke('tools:run', { id, args, confirmed }),
  },
  diagnostics: {
    info: () => invoke('diagnostics:info'),
    logs: (limit) => invoke('diagnostics:logs', limit),
    export: () => invoke('diagnostics:export'),
  },
  events: {
    onTrayAction: subscribe('tray:action'),
  },
})
