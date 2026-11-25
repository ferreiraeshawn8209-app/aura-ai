'use strict'

const crypto = require('node:crypto')
const path = require('node:path')
const { shell } = require('electron')
const elevenlabs = require('./elevenlabs.cjs')
const providers = require('./providers.cjs')
const { buildMessages } = require('./persona.cjs')
const { systemInfo, cpuPercent } = require('./diagnostics.cjs')
const { ConfirmationRequired } = require('./tools.cjs')
const { WakeSession } = require('./wake.cjs')

const ACTIVE_CHATS = new Map()
let wakeSession = null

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
  ipcMain.handle('app:hide', () => {
    getWindow()?.hide()
    return { hidden: true }
  })
  ipcMain.handle('app:quit', () => {
    context.app.quit()
    return { quitting: true }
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
    if (!['openrouter.apiKey', 'ollamaCloud.apiKey', 'elevenlabs.apiKey'].includes(name)) {
      throw new Error('That credential is not recognised.')
    }
    const stored = vault.set(name, value)
    diagnostics.info('A credential was saved.', { name })
    return stored
  })
  ipcMain.handle('secrets:clear', (_event, name) => {
    if (!['openrouter.apiKey', 'ollamaCloud.apiKey', 'elevenlabs.apiKey'].includes(String(name ?? ''))) {
      throw new Error('That credential is not recognised.')
    }
    const result = vault.remove(String(name))
    diagnostics.info('A credential was removed.', { name })
    return result
  })

  ipcMain.handle('providers:test', async () =>
    providers.testProviders({
      settings: settings.get(),
      vault,
      elevenLabs: { configured: vault.has('elevenlabs.apiKey') },
    }),
  )
  ipcMain.handle('providers:localModels', async () => providers.listOllamaModels(settings.get().ollamaBaseUrl))
  ipcMain.handle('providers:cloudModels', async () =>
    providers.listCloudModels({ settings: settings.get(), vault }),
  )
  ipcMain.handle('providers:elevenLabsVoices', async () => elevenlabs.listVoices(vault.get('elevenlabs.apiKey')))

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

    emit('start', {})
    try {
      const result = await providers.chat({
        settings: current,
        vault,
        messages,
        signal: controller.signal,
        onDelta: (delta) => emit('delta', { text: delta }),
        onRoute: (route) => emit('route', route),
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
      ACTIVE_CHATS.delete(requestId)
    }
  })

  ipcMain.handle('chat:stop', (_event, requestId) => {
    const controller = ACTIVE_CHATS.get(String(requestId ?? ''))
    if (!controller) return { stopped: false }
    controller.abort()
    return { stopped: true }
  })

  ipcMain.handle('conversations:list', () => conversations.list())
  ipcMain.handle('conversations:get', (_event, id) => conversations.get(String(id ?? '')))
  ipcMain.handle('conversations:create', () => conversations.create())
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
  ipcMain.handle('voice:status', () => ({ running: speech.running }))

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
    const fs = require('node:fs')
    const stamp = new Date().toISOString().replace(/[:.]/g, '-')
    const target = path.join(context.logDir, `aura-diagnostics-${stamp}.txt`)
    const header = [
      'Aura T1000 diagnostics',
      `Exported: ${new Date().toISOString()}`,
      `App: ${context.app.getVersion()}`,
      `Electron: ${process.versions.electron}  Node: ${process.versions.node}  Chrome: ${process.versions.chrome}`,
      `Platform: ${process.platform} ${process.arch}  OS: ${require('node:os').release()}`,
      '',
    ].join('\n')
    fs.mkdirSync(context.logDir, { recursive: true })
    fs.writeFileSync(target, `${header}${diagnostics.exportText()}\n`, 'utf8')
    shell.showItemInFolder(target)
    diagnostics.info('Diagnostics were exported.', { file: path.basename(target) })
    return { path: target }
  })

  return { info }
}

module.exports = { registerIpc }
