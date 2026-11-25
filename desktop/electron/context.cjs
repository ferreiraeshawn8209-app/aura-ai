'use strict'

const path = require('node:path')
const { ConversationStore } = require('./conversations.cjs')
const { Diagnostics, systemInfo } = require('./diagnostics.cjs')
const { SecretVault } = require('./secrets.cjs')
const { SettingsStore, WAKE_PHRASE } = require('./settings.cjs')
const { SpeechBridge } = require('./voice.cjs')
const { ToolRegistry } = require('./tools.cjs')

/**
 * Builds every long-lived service once, after Electron is ready (safeStorage needs the app).
 *
 * All mutable state lives under the app's own userData directory: settings, the encrypted vault,
 * conversations, notes and logs. Nothing is written into the repository or the user's documents.
 */
function createContext({ app, safeStorage, isPackaged }) {
  const userDataDir = app.getPath('userData')
  const dataDir = path.join(userDataDir, 'data')
  const logDir = path.join(userDataDir, 'logs')
  const scriptPath = isPackaged
    ? path.join(process.resourcesPath, 'scripts', 'speech-bridge.ps1')
    : path.join(__dirname, '..', 'scripts', 'speech-bridge.ps1')

  const diagnostics = new Diagnostics({ logDir })
  const settings = new SettingsStore({ dir: userDataDir })
  const vault = new SecretVault({
    filePath: path.join(userDataDir, 'secrets.bin'),
    safeStorage,
    logger: diagnostics,
  })
  const conversations = new ConversationStore({ dir: path.join(dataDir, 'conversations') })
  const tools = new ToolRegistry({
    dataDir,
    systemInfo: () =>
      systemInfo({
        appVersion: app.getVersion(),
        electronVersion: process.versions.electron,
        nodeVersion: process.versions.node,
        chromeVersion: process.versions.chrome,
        dataDir: userDataDir,
      }),
  })
  const speech = new SpeechBridge({ scriptPath, logger: diagnostics })

  diagnostics.info('Aura desktop started.', {
    version: app.getVersion(),
    packaged: Boolean(isPackaged),
    platform: process.platform,
  })

  return {
    app,
    userDataDir,
    dataDir,
    logDir,
    scriptPath,
    diagnostics,
    settings,
    vault,
    conversations,
    tools,
    speech,
    wakePhrase: WAKE_PHRASE,
  }
}

module.exports = { createContext }
