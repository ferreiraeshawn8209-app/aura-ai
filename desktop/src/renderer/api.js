const bridge = window.aura

function requireBridge() {
  if (!bridge) {
    throw new Error('Aura is not running with its desktop bridge, so this action is unavailable.')
  }
  return bridge
}

export const api = {
  available: Boolean(bridge),
  app: {
    info: () => requireBridge().app.info(),
    openDataFolder: () => requireBridge().app.openDataFolder(),
    openLogs: () => requireBridge().app.openLogs(),
    openExternal: (url) => requireBridge().app.openExternal(url),
  },
  settings: {
    get: () => requireBridge().settings.get(),
    update: (patch) => requireBridge().settings.update(patch),
    onChanged: (handler) => requireBridge().settings.onChanged(handler),
  },
  secrets: {
    status: () => requireBridge().secrets.status(),
    set: (name, value) => requireBridge().secrets.set(name, value),
    clear: (name) => requireBridge().secrets.clear(name),
  },
  providers: {
    localModels: () => requireBridge().providers.localModels(),
    cloudModels: () => requireBridge().providers.cloudModels(),
    elevenLabsVoices: () => requireBridge().providers.elevenLabsVoices(),
    pullModel: (model, requestId) => requireBridge().providers.pullModel(model, requestId),
    cancelPull: (requestId) => requireBridge().providers.cancelPull(requestId),
    onPullProgress: (handler) => requireBridge().providers.onPullProgress(handler),
    installLocalModel: (requestId) => requireBridge().providers.installLocalModel(requestId),
    cancelLocalModelInstall: (requestId) => requireBridge().providers.cancelLocalModelInstall(requestId),
    onLocalModelProgress: (handler) => requireBridge().providers.onLocalModelProgress(handler),
  },
  setup: {
    status: () => requireBridge().setup.status(),
  },
  chat: {
    send: (payload) => requireBridge().chat.send(payload),
    stop: (requestId) => requireBridge().chat.stop(requestId),
    approveTool: (requestId, callId, approved) => requireBridge().chat.approveTool(requestId, callId, approved),
    onEvent: (handler) => requireBridge().chat.onEvent(handler),
  },
  conversations: {
    list: () => requireBridge().conversations.list(),
    get: (id) => requireBridge().conversations.get(id),
    rename: (id, title) => requireBridge().conversations.rename(id, title),
    remove: (id) => requireBridge().conversations.remove(id),
    search: (query) => requireBridge().conversations.search(query),
  },
  voice: {
    probe: () => requireBridge().voice.probe(),
    start: (culture) => requireBridge().voice.start(culture),
    stop: () => requireBridge().voice.stop(),
    onEvent: (handler) => requireBridge().voice.onEvent(handler),
  },
  tts: {
    speak: (text) => requireBridge().tts.speak(text),
  },
  tools: {
    list: () => requireBridge().tools.list(),
    run: (id, args, confirmed = false) => requireBridge().tools.run(id, args, confirmed),
  },
  diagnostics: {
    info: () => requireBridge().diagnostics.info(),
    logs: (limit) => requireBridge().diagnostics.logs(limit),
    export: () => requireBridge().diagnostics.export(),
  },
  events: {
    onTrayAction: (handler) => requireBridge().events.onTrayAction(handler),
  },
}
