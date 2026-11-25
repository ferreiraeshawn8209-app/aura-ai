'use strict'

const fs = require('node:fs')
const path = require('node:path')
const { app, BrowserWindow, Menu, Tray, nativeImage, protocol, safeStorage, session, shell } = require('electron')
const { createContext } = require('./context.cjs')
const { registerIpc } = require('./ipc.cjs')

const isSmokeTest = process.argv.includes('--smoke-test')
const startHidden = process.argv.includes('--hidden')

let mainWindow = null
let tray = null
let context = null
let quitting = false
let trayNoticeShown = false

app.setAppUserModelId('com.aura.ai.desktop')

// A private scheme instead of file:// so the renderer can use ES modules and a strict CSP.
protocol.registerSchemesAsPrivileged([
  {
    scheme: 'aura',
    privileges: { standard: true, secure: true, supportFetchAPI: true, corsEnabled: true },
  },
])

if (!app.requestSingleInstanceLock()) {
  app.quit()
} else {
  app.on('second-instance', () => showWindow())
  app.whenReady().then(bootstrap).catch((error) => {
    console.error(`Aura failed to start: ${error?.message ?? error}`)
    app.exit(1)
  })
}

function assetPath(name) {
  return path.join(__dirname, '..', 'build', name)
}

function showWindow() {
  if (!mainWindow) return
  if (mainWindow.isMinimized()) mainWindow.restore()
  mainWindow.show()
  mainWindow.focus()
}

function createWindow() {
  const iconPath = assetPath('icon.png')
  const window = new BrowserWindow({
    width: 1440,
    height: 920,
    minWidth: 1000,
    minHeight: 660,
    show: false,
    backgroundColor: '#05070a',
    title: 'Aura T1000',
    titleBarStyle: 'hidden',
    titleBarOverlay: {
      color: '#05070a',
      symbolColor: '#8ce9f7',
      height: 40,
    },
    icon: iconPath,
    webPreferences: {
      preload: path.join(__dirname, 'preload.cjs'),
      contextIsolation: true,
      nodeIntegration: false,
      sandbox: true,
      spellcheck: true,
    },
  })

  window.loadURL('aura://app/index.html')
  window.once('ready-to-show', () => {
    if (!isSmokeTest && !startHidden) window.show()
  })
  window.on('close', (event) => {
    if (quitting) return
    if (context?.settings.get().closeToTray) {
      event.preventDefault()
      window.hide()
      if (!trayNoticeShown && tray) {
        trayNoticeShown = true
        tray.displayBalloon?.({
          title: 'Aura is still running',
          content: 'Aura keeps listening in the tray. Right-click the tray icon to quit.',
        })
      }
    }
  })
  window.on('closed', () => {
    if (mainWindow === window) mainWindow = null
  })
  window.webContents.setWindowOpenHandler(({ url }) => {
    if (/^https:\/\//i.test(url)) shell.openExternal(url)
    return { action: 'deny' }
  })
  window.webContents.on('will-navigate', (event, url) => {
    // Only the bundled UI may be navigated to; links go through the main process instead.
    if (!url.startsWith('aura://app/')) event.preventDefault()
  })
  return window
}

function createTray() {
  const iconPath = assetPath('icon.png')
  let image
  try {
    image = nativeImage.createFromPath(iconPath)
    if (image.isEmpty()) image = nativeImage.createEmpty()
    else image = image.resize({ width: 16, height: 16 })
  } catch {
    image = nativeImage.createEmpty()
  }
  try {
    tray = new Tray(image)
  } catch {
    tray = null
    return
  }
  const send = (action) => mainWindow?.webContents.send('tray:action', { action })
  tray.setToolTip('Aura T1000')
  tray.setContextMenu(
    Menu.buildFromTemplate([
      { label: 'Open Aura', click: () => showWindow() },
      { label: 'New conversation', click: () => { showWindow(); send('new-conversation') } },
      { type: 'separator' },
      { label: 'Diagnostics', click: () => { showWindow(); send('open-diagnostics') } },
      { type: 'separator' },
      {
        label: 'Quit Aura',
        click: () => {
          quitting = true
          app.quit()
        },
      },
    ]),
  )
  tray.on('click', () => showWindow())
}

const CONTENT_TYPES = {
  '.html': 'text/html; charset=utf-8',
  '.js': 'text/javascript; charset=utf-8',
  '.css': 'text/css; charset=utf-8',
  '.png': 'image/png',
}

/** Serves the bundled UI from disk; anything outside the renderer folder is refused. */
function registerAppProtocol() {
  const root = path.resolve(__dirname, '..', 'src', 'renderer')
  protocol.handle('aura', async (request) => {
    try {
      const { pathname } = new URL(request.url)
      const relative = decodeURIComponent(pathname).replace(/^\/+/, '') || 'index.html'
      const target = path.resolve(root, relative)
      if (target !== root && !target.startsWith(`${root}${path.sep}`)) {
        return new Response('Forbidden', { status: 403 })
      }
      const data = await fs.promises.readFile(target)
      return new Response(new Uint8Array(data), {
        headers: {
          'Content-Type': CONTENT_TYPES[path.extname(target).toLowerCase()] ?? 'application/octet-stream',
          'Cache-Control': 'no-store',
        },
      })
    } catch {
      return new Response('Not found', { status: 404 })
    }
  })
}

function applyPermissionPolicy() {
  // The renderer needs no device or browser permission: speech recognition runs in a Windows
  // process, and speech output uses the system voice or an audio file. Deny everything else.
  session.defaultSession.setPermissionRequestHandler((_webContents, _permission, callback) => callback(false))
  session.defaultSession.setPermissionCheckHandler(() => false)
}

async function bootstrap() {
  applyPermissionPolicy()
  registerAppProtocol()
  context = createContext({ app, safeStorage, isPackaged: app.isPackaged })
  registerIpc(context, { getWindow: () => mainWindow })
  mainWindow = createWindow()
  if (!isSmokeTest) createTray()

  try {
    app.setLoginItemSettings({
      openAtLogin: context.settings.get().launchAtLogin,
      args: ['--hidden'],
    })
  } catch {
    // Not fatal: the setting is applied on the next explicit save.
  }

  if (isSmokeTest) {
    await runSmokeTest()
  }
}

async function runSmokeTest() {
  const result = { ok: false }
  try {
    await new Promise((resolve, reject) => {
      // Generous on purpose: a cold start on a CI runner can be much slower than this PC.
      const timer = setTimeout(() => reject(new Error('The renderer did not load within 60 seconds.')), 60_000)
      mainWindow.webContents.once('did-finish-load', () => {
        clearTimeout(timer)
        resolve()
      })
      mainWindow.webContents.once('did-fail-load', (_event, code, description) => {
        clearTimeout(timer)
        reject(new Error(`The renderer failed to load: ${description} (${code}).`))
      })
    })
    result.renderer = await mainWindow.webContents.executeJavaScript(`(async () => {
      const wait = (ms) => new Promise((resolve) => setTimeout(resolve, ms));
      const pageErrors = [];
      window.addEventListener('error', (event) => pageErrors.push(String(event.message || 'script error')));
      window.addEventListener('unhandledrejection', (event) => {
        const reason = event.reason;
        pageErrors.push(String((reason && reason.message) || reason || 'unhandled rejection'));
      });
      await wait(500);
      const nav = [...document.querySelectorAll('[data-nav]')].map((node) => node.getAttribute('data-nav'));
      const api = window.aura ? Object.keys(window.aura) : [];
      const info = window.aura ? await window.aura.app.info() : null;
      const settings = window.aura ? await window.aura.settings.get() : null;
      const tools = window.aura ? await window.aura.tools.list() : [];
      const voices = typeof speechSynthesis === 'undefined' ? [] : speechSynthesis.getVoices().map((voice) => voice.name);

      // Open every screen and wait for it to draw, so a runtime error in any view fails the run.
      const views = [];
      for (const name of nav) {
        const button = document.querySelector('[data-nav="' + name + '"]');
        if (!button) {
          views.push({ name, rendered: false, characters: 0, renderError: 'no navigation button' });
          continue;
        }
        button.click();
        let container = null;
        let characters = 0;
        for (let attempt = 0; attempt < 80; attempt += 1) {
          await wait(100);
          container = document.querySelector('[data-view]');
          if (!container || container.dataset.view !== name) continue;
          characters = container.innerText.trim().length;
          if (characters >= 40) break;
        }
        const notice = container ? container.querySelector('.notice--warn') : null;
        const renderError = notice && /failed to render/i.test(notice.textContent || '') ? notice.textContent.trim() : '';
        views.push({
          name,
          rendered: Boolean(container) && container.dataset.view === name,
          characters,
          renderError,
        });
      }
      document.querySelector('[data-nav="dashboard"]')?.click();
      await wait(300);
      return {
        title: document.title,
        nav,
        api,
        wakePhrase: info && info.wakePhrase,
        providerMode: settings && settings.providerMode,
        toolCount: tools.length,
        voiceCount: voices.length,
        voiceSample: voices.slice(0, 3),
        nodeIsolated: typeof window.require === 'undefined' && typeof window.process === 'undefined',
        bodyCharacters: document.body.innerText.trim().length,
        renderedViews: document.querySelectorAll('[data-view]').length,
        views,
        pageErrors: pageErrors.slice(0, 5),
      };
    })()`)
    const probe = result.renderer
    const viewsOk =
      probe.views.length === probe.nav.length &&
      probe.views.every((view) => view.rendered && view.characters >= 40 && !view.renderError)
    result.ok =
      probe.nav.length >= 5 &&
      probe.api.length >= 8 &&
      probe.wakePhrase === 'yo, yo, yo' &&
      probe.toolCount >= 3 &&
      probe.nodeIsolated &&
      probe.bodyCharacters > 200 &&
      probe.renderedViews >= 1 &&
      viewsOk &&
      probe.pageErrors.length === 0
    if (!viewsOk || probe.pageErrors.length) {
      result.error = [
        ...probe.views
          .filter((view) => !view.rendered || view.characters < 40 || view.renderError)
          .map(
            (view) =>
              `${view.name}: ${
                view.renderError || (view.rendered ? `${view.characters} characters` : 'did not render')
              }`,
          ),
        ...probe.pageErrors.map((message) => `page error: ${message}`),
      ].join('; ')
    }
  } catch (error) {
    result.error = error?.message ?? String(error)
  }
  console.log(`SMOKE_RESULT ${JSON.stringify(result)}`)
  quitting = true
  app.exit(result.ok ? 0 : 1)
}

app.on('before-quit', () => {
  quitting = true
  try {
    context?.speech.stop()
  } catch {
    // Nothing to stop.
  }
})

app.on('window-all-closed', () => {
  if (process.platform !== 'darwin') app.quit()
})

app.on('activate', () => {
  if (!mainWindow) mainWindow = createWindow()
  else showWindow()
})
