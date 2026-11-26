'use strict'

const crypto = require('node:crypto')
const fs = require('node:fs')
const os = require('node:os')
const path = require('node:path')
const { shell } = require('electron')
const elevenlabs = require('./elevenlabs.cjs')
const providers = require('./providers.cjs')
const { buildMessages } = require('./persona.cjs')
const { systemInfo, cpuPercent } = require('./diagnostics.cjs')
const { ConfirmationRequired } = require('./tools.cjs')
const { runTurn } = require('./agent.cjs')
const { collectSetup } = require('./setup.cjs')
const { WakeSession } = require('./wake.cjs')
const { normalizeBaseUrl } = require('./settings.cjs')
const localModel = require('./local-model.cjs')

const ACTIVE_CHATS = new Map()
const ACTIVE_PULLS = new Map()
const ACTIVE_LOCAL_MODELS = new Map()
const SECRET_NAMES = ['openrouter.apiKey', 'ollamaCloud.apiKey', 'elevenlabs.apiKey']
const APPROVAL_TIMEOUT_MS = 120_000
/** Pending tool approvals, keyed `requestId:callId`; the value settles the waiting promise. */
const PENDING_APPROVALS = new Map()
let wakeSession = null

function approvalKey(requestId, callId) {
  return `${requestId}:${callId}`
}

function settleApprovals(requestId) {
  for (const [key, finish] of [...PENDING_APPROVALS]) {
    if (key.startsWith(`${requestId}:`)) finish(false)
  }
}

/**
 * Waits for the owner's decision on one tool call. A stop, a timeout or a missing answer all count
 * as a refusal, so a turn can never hang on an approval the owner never saw.
 */
function awaitApproval({ requestId, callId, signal }) {
  return new Promise((resolve) => {
    const key = approvalKey(requestId, callId)
    let settled = false
    const finish = (approved) => {
      if (settled) return
      settled = true
      clearTimeout(timer)
      signal?.removeEventListener('abort', onAbort)
      PENDING_APPROVALS.delete(key)
      resolve(approved)
    }
    const onAbort = () => finish(false)
    const timer = setTimeout(() => finish(false), APPROVAL_TIMEOUT_MS)
    if (signal?.aborted) {
      finish(false)
      return
    }
    PENDING_APPROVALS.set(key, finish)
    signal?.addEventListener('abort', onAbort, { once: true })
  })
}

function senderFor(event) {
  const sender = event.sender
  return {
    send(channel, payload) {
      if (!sender.isDestroyed()) sender.send(channel, payload)
    },
  }
}

/**
 * Registers every renderer-facing operation.
 *
 * Rules applied here: every payload is validated, secrets never travel to the renderer (only their
 * names), confirmation is required for consequential tools, and a failed request returns a readable
 * message instead of a stack trace.
 */
function registerIpc(context, { getWindow }) {
  const { ipcMain } = require('electron')
  const { settings, vault, conversations, tools, speech, diagnostics } = context

  const info = () => ({
    version: context.app.getVersion(),
    name: 'Aura T1000',
    wakePhrase: context.wakePhrase,
    dataDir: context.userDataDir,
    settingsPath: path.join(context.userDataDir, 'settings.json'),
    logPath: path.join(context.logDir, 'aura-desktop.log'),
    secretsAvailable: vault.available(),
    system: systemInfo({
      appVersion: context.app.getVersion(),
      electronVersion: process.versions.electron,
      nodeVersion: process.versions.node,
      chromeVersion: process.versions.chrome,
      dataDir: context.userDataDir,
    }),
    conversationCount: conversations.list().length,
  })

  ipcMain.handle('app:info', info)
  ipcMain.handle('app:openDataFolder', async () => shell.openPath(context.userDataDir))
  ipcMain.handle('app:openLogs', async () => shell.openPath(context.logDir))
  ipcMain.handle('app:openExternal', async (_event, url) => {
    const value = String(url ?? '')
    if (!/^https:\/\/[^\s]+$/i.test(value)) throw new Error('Only https links can be opened.')
    await shell.openExternal(value)
    return { opened: true }
  })
  ipcMain.handle('settings:get', () => settings.get())
  ipcMain.handle('settings:update', (_event, patch) => {
    const result = settings.update(patch)
    if (result.settings.launchAtLogin !== undefined) {
      try {
        context.app.setLoginItemSettings({
          openAtLogin: result.settings.launchAtLogin,
          args: ['--hidden'],
        })
      } catch (error) {
        diagnostics.warn('The start-at-login setting could not be applied.', { reason: error.message })
      }
    }
    getWindow()?.webContents.send('settings:changed', result.settings)
    return result
  })

  ipcMain.handle('secrets:status', () => ({
    available: vault.available(),
    names: vault.names(),
    configured: {
      openrouter: vault.has('openrouter.apiKey'),
      ollamaCloud: vault.has('ollamaCloud.apiKey'),
      elevenlabs: vault.has('elevenlabs.apiKey'),
    },
  }))
  ipcMain.handle('secrets:set', (_event, payload) => {
    const name = String(payload?.name ?? '')
    const value = String(payload?.value ?? '')
    if (!SECRET_NAMES.includes(name)) throw new Error('That credential is not recognised.')
    const stored = vault.set(name, value)
    diagnostics.info('A credential was saved.', { name })
    return stored
  })
  ipcMain.handle('secrets:clear', (_event, name) => {
    if (!SECRET_NAMES.includes(String(name ?? ''))) throw new Error('That credential is not recognised.')
    const result = vault.remove(String(name))
    diagnostics.info('A credential was removed.', { name })
    return result
  })

  ipcMain.handle('providers:localModels', async () => providers.listOllamaModels(settings.get().ollamaBaseUrl))
  ipcMain.handle('providers:cloudModels', async () =>
    providers.listCloudModels({ settings: settings.get(), vault }),
  )
  ipcMain.handle('providers:elevenLabsVoices', async () => elevenlabs.listVoices(vault.get('elevenlabs.apiKey')))

  ipcMain.handle('setup:status', async () =>
    collectSetup({ settings: settings.get(), vault, probeOllama: providers.probeOllama }),
  )
  ipcMain.handle('providers:pullModel', async (event, payload) => {
    const model = String(payload?.model ?? '').trim()
    if (!model || model.length > 180) return { ok: false, error: 'Choose a model to pull first.' }
    // The renderer picks the id so it can stop a pull it started before the first progress event, so
    // the id it sends is the id used; a missing, malformed or duplicate one is refused, never replaced.
    const requestId = String(payload?.requestId ?? '')
    if (!/^[a-zA-Z0-9_-]{8,64}$/.test(requestId) || ACTIVE_PULLS.has(requestId)) {
      return { ok: false, error: 'That pull request was not accepted, so nothing was downloaded.' }
    }
    const controller = new AbortController()
    ACTIVE_PULLS.set(requestId, controller)
    const channel = senderFor(event)
    const emit = (progress) => channel.send('setup:pullProgress', { requestId, model, ...progress })
    emit({ status: 'starting', completed: 0, total: 0 })
    try {
      const result = await providers.pullOllamaModel({
        baseUrl: settings.get().ollamaBaseUrl,
        model,
        signal: controller.signal,
        onProgress: emit,
      })
      diagnostics.info('An Ollama model pull finished.', { model })
      return { ok: true, requestId, ...result }
    } catch (error) {
      const cancelled = controller.signal.aborted
      if (cancelled) diagnostics.info('An Ollama model pull was stopped.', { model })
      else diagnostics.warn('An Ollama model pull failed.', { model, reason: error.message })
      return { ok: false, cancelled, requestId, error: cancelled ? 'Stopped.' : error.message }
    } finally {
      ACTIVE_PULLS.delete(requestId)
    }
  })
  ipcMain.handle('providers:cancelPull', (_event, requestId) => {
    const controller = ACTIVE_PULLS.get(String(requestId ?? ''))
    if (!controller) return { stopped: false }
    controller.abort()
    return { stopped: true }
  })

  ipcMain.handle('providers:installLocalModel', async (event, payload) => {
    const requestId = String(payload?.requestId ?? '')
    if (!/^[a-zA-Z0-9_-]{8,64}$/.test(requestId) || ACTIVE_LOCAL_MODELS.has(requestId)) {
      return { ok: false, error: 'That install request was not accepted, so nothing was installed.' }
    }
    const controller = new AbortController()
    ACTIVE_LOCAL_MODELS.set(requestId, controller)
    const channel = senderFor(event)
    const emit = (progress) =>
      channel.send('setup:localModelProgress', {
        requestId,
        model: localModel.WIZARDLM.tag,
        ...progress,
      })
    const modelDir = path.join(context.userDataDir, 'models')
    const baseUrl = normalizeBaseUrl(settings.get().ollamaBaseUrl, 'http://127.0.0.1:11434')
    const run = (command, args, options = {}) =>
      new Promise((resolve, reject) => {
        const child = require('node:child_process').spawn(command, args, { ...options, stdio: 'ignore' })
        child.on('error', reject)
        child.on('exit', (code, signal) => {
          if (code === 0) return resolve()
          reject(new Error(`${command} ${args.join(' ')} failed (${signal ?? `exit code ${code}`})`))
        })
      })
    emit({ status: 'starting', completed: 0, total: localModel.WIZARDLM.bytes })
    try {
      const result = await localModel.installWizardLM({
        modelDir,
        baseUrl,
        run,
        fetchImpl: fetch,
        signal: controller.signal,
        onProgress: emit,
        logger: diagnostics,
      })
      diagnostics.info('The local model was installed.', { model: result.model })
      return { ok: true, requestId, ...result }
    } catch (error) {
      const cancelled = controller.signal.aborted
      if (cancelled) diagnostics.info('The local model install was stopped.', {})
      else diagnostics.warn('The local model install failed.', { reason: error.message })
      return { ok: false, cancelled, requestId, error: cancelled ? 'Stopped.' : error.message }
    } finally {
      ACTIVE_LOCAL_MODELS.delete(requestId)
    }
  })
  ipcMain.handle('providers:cancelLocalModelInstall', (_event, requestId) => {
    const controller = ACTIVE_LOCAL_MODELS.get(String(requestId ?? ''))
    if (!controller) return { stopped: false }
    controller.abort()
    return { stopped: true }
  })

  ipcMain.handle('chat:send', async (event, payload) => {
    const text = String(payload?.text ?? '').trim()
    if (!text) return { ok: false, error: 'Type a message first.' }
    if (text.length > 24_000) return { ok: false, error: 'That message is too long.' }

    let conversationId = typeof payload?.conversationId === 'string' ? payload.conversationId : ''
    try {
      if (!conversationId) conversationId = conversations.create().id
      conversations.append(conversationId, { role: 'user', content: text })
    } catch (error) {
      return { ok: false, error: error.message }
    }

    const conversation = conversations.get(conversationId)
    const current = settings.get()
    const messages = buildMessages({ conversation, settings: current, tools: tools.list() })
    const requestId = crypto.randomUUID()
    const controller = new AbortController()
    ACTIVE_CHATS.set(requestId, controller)
    const channel = senderFor(event)
    const emit = (type, data = {}) => channel.send('chat:event', { requestId, type, conversationId, ...data })

    // Tool execution stays here, in the main process: the model can request a tool, but only this
    // gate decides whether it runs, and a consequential tool waits for the owner's answer.
    const toolRunner = async ({ toolId, callId, args }) => {
      let tool
      try {
        tool = tools.get(toolId)
      } catch (error) {
        return { ok: false, error: error.message }
      }
      if (tool.requiresConfirmation) {
        const approved = await awaitApproval({ requestId, callId, signal: controller.signal })
        if (!approved) return { denied: true }
      }
      try {
        const result = await tools.run(toolId, args, { confirmed: tool.requiresConfirmation })
        diagnostics.info('A tool ran during a chat turn.', { tool: result.tool, risk: result.risk })
        return { ok: true, ...result }
      } catch (error) {
        diagnostics.warn('A tool failed during a chat turn.', { tool: toolId, reason: error.message })
        return { ok: false, error: error.message }
      }
    }

    emit('start', {})
    try {
      const result = await runTurn({
        chat: providers.chat,
        toolRunner,
        settings: current,
        vault,
        messages,
        tools,
        signal: controller.signal,
        onDelta: (delta) => emit('delta', { text: delta }),
        onRoute: (route) => emit('route', route),
        onToolEvent: (toolEvent) => emit('tool', toolEvent),
        logger: diagnostics,
      })
      const saved = conversations.append(conversationId, {
        role: 'assistant',
        content: result.text,
        provider: result.provider,
        model: result.model,
        latencyMs: result.latencyMs,
      })
      diagnostics.info('Reply completed.', {
        provider: result.provider,
        model: result.model,
        latencyMs: result.latencyMs,
        characters: result.text.length,
      })
      emit('done', {
        provider: result.provider,
        model: result.model,
        latencyMs: result.latencyMs,
        fellBack: result.fellBack,
        routeReason: result.routeReason,
        title: saved.title,
        // The streamed text is raw; the renderer formats it once the turn is complete.
        text: result.text,
      })
      return {
        ok: true,
        requestId,
        conversationId,
        title: saved.title,
        text: result.text,
        provider: result.provider,
        model: result.model,
        latencyMs: result.latencyMs,
        fellBack: result.fellBack,
        routeReason: result.routeReason,
      }
    } catch (error) {
      const cancelled = controller.signal.aborted
      if (!cancelled) diagnostics.error('Chat request failed.', { message: error.message })
      emit(cancelled ? 'cancelled' : 'error', { message: cancelled ? 'Stopped.' : error.message })
      return { ok: false, error: cancelled ? 'Stopped.' : error.message, cancelled, requestId, conversationId }
    } finally {
      settleApprovals(requestId)
      ACTIVE_CHATS.delete(requestId)
    }
  })

  ipcMain.handle('chat:stop', (_event, requestId) => {
    const controller = ACTIVE_CHATS.get(String(requestId ?? ''))
    if (!controller) return { stopped: false }
    controller.abort()
    return { stopped: true }
  })

  ipcMain.handle('chat:toolApproval', (_event, payload) => {
    const requestId = String(payload?.requestId ?? '')
    const callId = String(payload?.callId ?? '')
    const finish = PENDING_APPROVALS.get(approvalKey(requestId, callId))
    if (!finish) return { accepted: false }
    const approved = payload?.approved === true
    finish(approved)
    diagnostics.info('A chat tool approval was answered.', { approved })
    return { accepted: true, approved }
  })

  ipcMain.handle('conversations:list', () => conversations.list())
  ipcMain.handle('conversations:get', (_event, id) => conversations.get(String(id ?? '')))
  ipcMain.handle('conversations:rename', (_event, payload) =>
    conversations.rename(String(payload?.id ?? ''), String(payload?.title ?? '')),
  )
  ipcMain.handle('conversations:delete', (_event, payload) => {
    if (payload?.confirmed !== true) throw new Error('Deleting a conversation needs confirmation.')
    const result = conversations.remove(String(payload?.id ?? ''))
    diagnostics.info('A conversation was deleted.', { id: result.id })
    return result
  })
  ipcMain.handle('conversations:search', (_event, query) => conversations.search(String(query ?? '')))

  ipcMain.handle('voice:probe', async () => {
    const result = await speech.runProbe({ culture: settings.get().wakeCulture })
    diagnostics.info('Speech recognizer probe finished.', {
      ok: result.ok,
      count: result.recognizers.length,
      error: result.error,
    })
    return result
  })
  ipcMain.handle('voice:start', (event, payload) => {
    const current = settings.get()
    const channel = senderFor(event)
    // The wake phrase decision lives in the main process so there is one implementation for the
    // desktop app, and the renderer only has to act on it.
    wakeSession = new WakeSession({ acknowledgement: current.acknowledgement })
    const started = speech.start({
      culture: typeof payload?.culture === 'string' ? payload.culture : current.wakeCulture,
      onEvent: (voiceEvent) => {
        if (voiceEvent.type === 'final') {
          const decision = wakeSession.handleFinal(voiceEvent.text)
          diagnostics.info('Speech recognised.', {
            characters: String(voiceEvent.text ?? '').length,
            confidence: voiceEvent.confidence,
            action: decision.action,
          })
          channel.send('voice:event', { ...voiceEvent, decision })
          return
        }
        if (voiceEvent.type === 'error') diagnostics.warn('Speech recognition reported a problem.', { message: voiceEvent.message })
        channel.send('voice:event', voiceEvent)
      },
    })
    return { ...started, running: speech.running }
  })
  ipcMain.handle('voice:stop', () => {
    const result = speech.stop()
    wakeSession = null
    diagnostics.info('Speech recognition stopped.', { stopped: result.stopped })
    return result
  })

  ipcMain.handle('tts:speak', async (_event, payload) => {
    const text = String(payload?.text ?? '').trim()
    if (!text) return { kind: 'off' }
    const current = settings.get()
    if (current.voiceOutput === 'off') return { kind: 'off' }
    if (current.voiceOutput === 'elevenlabs') {
      const apiKey = vault.get('elevenlabs.apiKey')
      if (!apiKey || !current.elevenLabsVoiceId) {
        return { kind: 'system', fallbackReason: 'No ElevenLabs key or voice is configured, so the Windows voice was used.' }
      }
      try {
        const audio = await elevenlabs.synthesize({
          apiKey,
          text,
          voiceId: current.elevenLabsVoiceId,
          speed: current.elevenLabsSpeed,
        })
        return { kind: 'audio', ...audio }
      } catch (error) {
        diagnostics.warn('ElevenLabs speech failed; the Windows voice was used instead.', { reason: error.message })
        return { kind: 'system', fallbackReason: error.message }
      }
    }
    return { kind: 'system' }
  })

  ipcMain.handle('tools:list', () => tools.list())
  ipcMain.handle('tools:run', async (_event, payload) => {
    try {
      const result = await tools.run(String(payload?.id ?? ''), payload?.args ?? {}, {
        confirmed: payload?.confirmed === true,
      })
      diagnostics.info('A tool ran.', { tool: result.tool, risk: result.risk })
      return { ok: true, ...result }
    } catch (error) {
      if (error instanceof ConfirmationRequired) {
        return { ok: false, confirmationRequired: true, toolId: error.toolId, risk: error.risk, error: error.message }
      }
      diagnostics.warn('A tool failed.', { tool: payload?.id, reason: error.message })
      return { ok: false, error: error.message }
    }
  })

  ipcMain.handle('diagnostics:info', async () => ({
    ...info(),
    cpuPercent: await cpuPercent(),
    providers: await providers.testProviders({
      settings: settings.get(),
      vault,
      elevenLabs: { configured: vault.has('elevenlabs.apiKey') },
    }),
    voice: { running: speech.running },
  }))
  ipcMain.handle('diagnostics:logs', (_event, limit) => ({
    recent: diagnostics.recent(Math.min(Number(limit) || 120, 500)),
    file: diagnostics.readLogFile(200),
  }))
  ipcMain.handle('diagnostics:export', async () => {
    const stamp = new Date().toISOString().replace(/[:.]/g, '-')
    const target = path.join(context.logDir, `aura-diagnostics-${stamp}.txt`)
    const header = [
      'Aura T1000 diagnostics',
      `Exported: ${new Date().toISOString()}`,
      `App: ${context.app.getVersion()}`,
      `Electron: ${process.versions.electron}  Node: ${process.versions.node}  Chrome: ${process.versions.chrome}`,
      `Platform: ${process.platform} ${process.arch}  OS: ${os.release()}`,
      '',
    ].join('\n')
    fs.mkdirSync(context.logDir, { recursive: true })
    fs.writeFileSync(target, `${header}${diagnostics.exportText()}\n`, 'utf8')
    shell.showItemInFolder(target)
    diagnostics.info('Diagnostics were exported.', { file: path.basename(target) })
    return { path: target }
  })
}

module.exports = { registerIpc }
