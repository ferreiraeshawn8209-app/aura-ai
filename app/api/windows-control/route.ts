import { execFile as execFileCallback, spawn } from 'node:child_process'
import { randomBytes, timingSafeEqual } from 'node:crypto'
import { createServer, type IncomingMessage, type Server, type ServerResponse } from 'node:http'
import { homedir, networkInterfaces } from 'node:os'
import path from 'node:path'
import { promisify } from 'node:util'
import { listSavedOllamaModels } from '../ollama/saved-models'
import { startPhoneOllamaHelper } from '../ollama/start/helper'
import { parseSafeWebsiteUrl } from './website-url'
import { normalizeUserFileScope, openUserFile, searchUserFiles, type UserFileScope } from './user-files'
import { validateDesktopTextEntry } from './desktop-text-entry'
import { isSensitiveDesktopControl, validateDesktopControlTarget } from './desktop-control-policy'
import { removeApplicationFrameHostDuplicates } from './desktop-window-policy'
import { startMenuAppFolderTarget } from './start-menu-app-id'
import { fileWindowTitleMatches } from './open-file-verification'

export const runtime = 'nodejs'

const execFile = promisify(execFileCallback)
const START_MENU_QUERY = [
  "$ErrorActionPreference = 'Stop'",
  "Get-StartApps | ForEach-Object { [PSCustomObject]@{ name = $_.Name; appId = $_.AppID } } | ConvertTo-Json -Compress",
].join('; ')
const OPEN_WINDOWS_QUERY = [
  "$ErrorActionPreference = 'Stop'",
  `Add-Type -TypeDefinition 'using System; using System.Text; using System.Runtime.InteropServices; public static class AuraWindowEnumerator { public delegate bool EnumWindowsCallback(IntPtr handle, IntPtr state); [DllImport("user32.dll")] public static extern bool EnumWindows(EnumWindowsCallback callback, IntPtr state); [DllImport("user32.dll")] public static extern bool IsWindowVisible(IntPtr handle); [DllImport("user32.dll", CharSet=CharSet.Unicode)] public static extern int GetWindowText(IntPtr handle, StringBuilder text, int maxCount); [DllImport("user32.dll")] public static extern uint GetWindowThreadProcessId(IntPtr handle, out uint processId); }'`,
  '$windows = New-Object System.Collections.Generic.List[object]',
  '$callback = [AuraWindowEnumerator+EnumWindowsCallback]{ param([IntPtr]$handle, [IntPtr]$state); try { if ([AuraWindowEnumerator]::IsWindowVisible($handle)) { $text = New-Object System.Text.StringBuilder 1024; [void][AuraWindowEnumerator]::GetWindowText($handle, $text, $text.Capacity); $title = $text.ToString().Trim(); if ($title) { [uint32]$ownerId = 0; [void][AuraWindowEnumerator]::GetWindowThreadProcessId($handle, [ref]$ownerId); $process = Get-Process -Id ([int]$ownerId) -ErrorAction SilentlyContinue; if ($process) { [void]$windows.Add([PSCustomObject]@{ title = $title; processName = $process.ProcessName; processId = $process.Id; windowHandle = $handle.ToInt64() }) } } } } catch { }; return $true }',
  '[void][AuraWindowEnumerator]::EnumWindows($callback, [IntPtr]::Zero)',
  '$windows | ConvertTo-Json -Compress',
].join('; ')

type StartMenuEntry = { name: string; appId: string }
type DesktopWindow = { title: string; processName: string; processId: number; windowHandle: number }
type DesktopControl = { name: string; type: string; automationId: string }
type DesktopWindowText = { text: string; truncated: boolean }
type PhoneAgentDispatch = (request: Request) => Promise<Response>
type PhoneAgentListener = { address: string; server: Server }
type PhonePairingState = {
  token: string | null
  listeners: PhoneAgentListener[]
  dispatch: PhoneAgentDispatch | null
}
type AuraGlobal = typeof globalThis & { __auraPhonePairingState?: PhonePairingState }
let startMenuAppsCache: { value: StartMenuEntry[]; expiresAt: number } | null = null
let startMenuAppsRequest: Promise<StartMenuEntry[]> | null = null
const phonePairingState = (globalThis as AuraGlobal).__auraPhonePairingState ??= {
  token: null,
  listeners: [],
  dispatch: null,
}
const PHONE_AGENT_PORT = 3002

function localRequestAllowed(request: Request) {
  const url = new URL(request.url)
  const host = request.headers.get('host')?.replace(/:\d+$/, '').replace(/^\[(.*)\]$/, '$1') ?? url.hostname
  const isLoopbackHost = host === 'localhost' || host === '127.0.0.1' || host === '::1'
  const origin = request.headers.get('origin')
  const fetchSite = request.headers.get('sec-fetch-site')
  return isLoopbackHost && (!origin || origin === url.origin) && (!fetchSite || fetchSite === 'same-origin' || fetchSite === 'none')
}

function isPrivateIpv4(host: string) {
  const octets = host.split('.')
  if (octets.length !== 4 || octets.some((part) => !/^\d{1,3}$/.test(part))) return false
  const ip = octets.map(Number)
  if (ip.some((part) => part < 0 || part > 255)) return false
  return ip[0] === 10 ||
    (ip[0] === 172 && ip[1] >= 16 && ip[1] <= 31) ||
    (ip[0] === 192 && ip[1] === 168)
}

function privateLanHost(request: Request) {
  const raw = request.headers.get('host')?.trim() ?? ''
  const host = raw.replace(/^\[(.*)\](?::\d+)?$/, '$1').replace(/:\d+$/, '')
  return isPrivateIpv4(host)
}

function validPhoneAuthorization(request: Request) {
  const expectedToken = phonePairingState.token
  if (!expectedToken || !privateLanHost(request)) return false
  // Native Android requests carry neither Origin nor Fetch Metadata. Reject
  // browser-originated LAN calls so the bearer code cannot be abused via CSRF.
  if (request.headers.has('origin') || request.headers.has('sec-fetch-site')) return false
  const supplied = request.headers.get('authorization') ?? ''
  const prefix = 'Bearer '
  if (!supplied.startsWith(prefix)) return false
  const candidate = Buffer.from(supplied.slice(prefix.length))
  const expected = Buffer.from(expectedToken)
  return candidate.length === expected.length && timingSafeEqual(candidate, expected)
}

function phoneRequestAllowed(request: Request) {
  return localRequestAllowed(request) || validPhoneAuthorization(request)
}

function getPrivateLanAddresses() {
  const addresses = Object.values(networkInterfaces()).flatMap((entries) =>
    (entries ?? []).flatMap((entry) => !entry.internal && entry.family === 'IPv4' && isPrivateIpv4(entry.address) ? [entry.address] : []),
  )
  return [...new Set(addresses)]
}

function writePhoneAgentError(response: ServerResponse, status: number, message: string) {
  const body = Buffer.from(JSON.stringify({ error: message }))
  response.writeHead(status, {
    'Cache-Control': 'no-store',
    'Content-Length': body.length,
    'Content-Type': 'application/json; charset=utf-8',
    'X-Content-Type-Options': 'nosniff',
  })
  response.end(body)
}

async function handlePhoneAgentHttpRequest(request: IncomingMessage, response: ServerResponse) {
  const method = request.method?.toUpperCase()
  if (method !== 'GET' && method !== 'POST') {
    writePhoneAgentError(response, 405, 'Use GET or POST for the paired Windows agent.')
    return
  }

  const host = request.headers.host
  if (!host) {
    writePhoneAgentError(response, 400, 'The PC address was missing from the request.')
    return
  }

  let requestUrl: URL
  try {
    requestUrl = new URL(request.url ?? '/', `http://${host}`)
  } catch {
    writePhoneAgentError(response, 400, 'The Windows agent request address was invalid.')
    return
  }
  if (requestUrl.pathname !== '/api/windows-control') {
    writePhoneAgentError(response, 404, 'Aura only exposes the paired Windows agent on this port.')
    return
  }

  let body = ''
  if (method === 'POST') {
    const maxBodyBytes = 32 * 1024
    const contentLength = Number(request.headers['content-length'] ?? 0)
    if (Number.isFinite(contentLength) && contentLength > maxBodyBytes) {
      writePhoneAgentError(response, 413, 'The Windows agent request is too large.')
      request.resume()
      return
    }
    const chunks: Buffer[] = []
    let totalBytes = 0
    for await (const chunk of request) {
      const bytes = Buffer.isBuffer(chunk) ? chunk : Buffer.from(chunk)
      totalBytes += bytes.length
      if (totalBytes > maxBodyBytes) {
        writePhoneAgentError(response, 413, 'The Windows agent request is too large.')
        request.resume()
        return
      }
      chunks.push(bytes)
    }
    body = Buffer.concat(chunks).toString('utf8')
  }

  const dispatch = phonePairingState.dispatch
  if (!dispatch) {
    writePhoneAgentError(response, 503, 'The paired Windows agent is not ready. Recreate the pairing code from Aura on the PC.')
    return
  }

  try {
    const headers = new Headers()
    for (const [name, value] of Object.entries(request.headers)) {
      if (typeof value === 'string') headers.set(name, value)
      else if (Array.isArray(value)) headers.set(name, value.join(', '))
    }
    const webRequest = new Request(requestUrl, {
      method,
      headers,
      ...(method === 'POST' ? { body } : {}),
    })
    const result = await dispatch(webRequest)
    const resultBody = Buffer.from(await result.arrayBuffer())
    response.writeHead(result.status, Object.fromEntries(result.headers.entries()))
    response.end(resultBody)
  } catch {
    writePhoneAgentError(response, 500, 'Aura could not complete the paired Windows agent request.')
  }
}

async function closePhoneAgentListeners(listeners = phonePairingState.listeners) {
  phonePairingState.listeners = []
  await Promise.all(listeners.map(({ server }) => new Promise<void>((resolve) => {
    if (!server.listening) {
      resolve()
      return
    }
    server.close(() => resolve())
  })))
}

async function ensurePhoneAgentListeners(addresses: string[]) {
  const targets = [...new Set(addresses.filter(isPrivateIpv4))]
  if (!targets.length) throw new Error('Windows did not report a private Wi-Fi address for this PC.')
  const currentTargets = phonePairingState.listeners.map(({ address }) => address).sort()
  if (
    currentTargets.length === targets.length &&
    currentTargets.every((address, index) => address === [...targets].sort()[index]) &&
    phonePairingState.listeners.every(({ server }) => server.listening)
  ) return

  await closePhoneAgentListeners()
  const started: PhoneAgentListener[] = []
  try {
    for (const address of targets) {
      const server = createServer((request, response) => { void handlePhoneAgentHttpRequest(request, response) })
      await new Promise<void>((resolve, reject) => {
        const onError = (error: Error) => reject(error)
        server.once('error', onError)
        server.listen(PHONE_AGENT_PORT, address, () => {
          server.removeListener('error', onError)
          server.on('error', (error) => console.error('Aura paired Windows agent listener error:', error.message))
          resolve()
        })
      })
      started.push({ address, server })
    }
  } catch (error) {
    await closePhoneAgentListeners(started)
    const detail = error instanceof Error ? error.message : 'port is unavailable'
    throw new Error(`Aura could not open its private phone connection on port ${PHONE_AGENT_PORT}: ${detail}`)
  }
  phonePairingState.listeners = started
}

async function loadStartMenuApps(): Promise<StartMenuEntry[]> {
  const { stdout } = await execFile(
    'powershell.exe',
    ['-NoLogo', '-NoProfile', '-NonInteractive', '-Command', START_MENU_QUERY],
    { windowsHide: true, timeout: 30_000, maxBuffer: 2 * 1024 * 1024, encoding: 'utf8' },
  )
  const raw = stdout.trim()
  if (!raw) return []
  const parsed: unknown = JSON.parse(raw)
  const entries = Array.isArray(parsed) ? parsed : [parsed]
  return entries.flatMap((entry) => {
    if (!entry || typeof entry !== 'object') return []
    const app = entry as { name?: unknown; appId?: unknown }
    return typeof app.name === 'string' && typeof app.appId === 'string' && app.name.trim() && app.appId.trim()
      ? [{ name: app.name.trim(), appId: app.appId.trim() }]
      : []
  })
}

async function getStartMenuApps(): Promise<StartMenuEntry[]> {
  if (startMenuAppsCache && startMenuAppsCache.expiresAt > Date.now()) return startMenuAppsCache.value
  if (!startMenuAppsRequest) startMenuAppsRequest = loadStartMenuApps()
  try {
    const apps = await startMenuAppsRequest
    startMenuAppsCache = { value: apps, expiresAt: Date.now() + 900_000 }
    return apps
  } finally {
    startMenuAppsRequest = null
  }
}

async function getOpenWindows(): Promise<DesktopWindow[]> {
  const { stdout } = await execFile(
    'powershell.exe',
    ['-NoLogo', '-NoProfile', '-NonInteractive', '-Command', OPEN_WINDOWS_QUERY],
    { windowsHide: true, timeout: 15_000, maxBuffer: 1024 * 1024, encoding: 'utf8' },
  )
  const raw = stdout.trim()
  if (!raw) return []
  const parsed: unknown = JSON.parse(raw)
  const entries = Array.isArray(parsed) ? parsed : [parsed]
  const windows = entries.flatMap((entry) => {
    if (!entry || typeof entry !== 'object') return []
    const window = entry as { title?: unknown; processName?: unknown; processId?: unknown; windowHandle?: unknown }
    return typeof window.title === 'string' && window.title.trim() &&
      typeof window.processName === 'string' && Number.isSafeInteger(Number(window.processId)) &&
      Number(window.processId) > 0 && Number.isSafeInteger(Number(window.windowHandle)) && Number(window.windowHandle) > 0
      ? [{ title: window.title.trim(), processName: window.processName.trim(), processId: Number(window.processId), windowHandle: Number(window.windowHandle) }]
      : []
  })
  return removeApplicationFrameHostDuplicates(windows)
}

function runPowerShell(command: string, timeout = 15_000): Promise<string> {
  const encodedCommand = Buffer.from(command, 'utf16le').toString('base64')
  return execFile(
    'powershell.exe',
    ['-NoLogo', '-NoProfile', '-NonInteractive', '-EncodedCommand', encodedCommand],
    { windowsHide: true, timeout, maxBuffer: 1024 * 1024, encoding: 'utf8' },
  ).then(({ stdout }) => stdout.trim()).catch((error: unknown) => {
    const detail = error && typeof error === 'object' && 'stderr' in error && typeof error.stderr === 'string' ? error.stderr : ''
    const safeDetails = [
      'That window is no longer available.',
      'Windows did not expose controls for that window.',
      'Windows did not allow Aura to bring that window to the front.',
      'Windows did not find an editable field with that exact name.',
      'More than one editable text field has that name; use a more specific name.',
      'Aura will not type into password fields.',
      'The named field is read-only.',
      'Windows did not expose a writable text control for that field.',
      'Windows did not confirm the exact text in the field.',
    ]
    const known = safeDetails.find((message) => detail.includes(message))
    if (known) throw new Error(known)
    if (error && typeof error === 'object' && 'killed' in error && error.killed) throw new Error('Windows desktop automation timed out.')
    throw new Error('Windows could not complete the desktop action.')
  })
}

async function focusDesktopWindow(window: DesktopWindow): Promise<void> {
  const processId = Number.isSafeInteger(window.processId) ? window.processId : 0
  const windowHandle = Number.isSafeInteger(window.windowHandle) ? window.windowHandle : 0
  if (processId < 1 || windowHandle < 1) throw new Error('Windows returned an invalid window identifier.')
  const output = await runPowerShell([
    "$ErrorActionPreference = 'Stop'",
    "Add-Type -TypeDefinition 'using System; using System.Runtime.InteropServices; public static class AuraDesktopWindow { [DllImport(\"user32.dll\")] public static extern bool IsWindow(IntPtr handle); [DllImport(\"user32.dll\")] public static extern bool ShowWindow(IntPtr handle, int command); [DllImport(\"user32.dll\")] public static extern bool SetForegroundWindow(IntPtr handle); }'",
    `$process = Get-Process -Id ${processId} -ErrorAction Stop; $handle = [IntPtr]::new([Int64]${windowHandle})`,
    'if (-not [AuraDesktopWindow]::IsWindow($handle)) { throw \'That window is no longer available.\' }',
    '[void][AuraDesktopWindow]::ShowWindow($handle, 9)',
    'Start-Sleep -Milliseconds 100',
    '$activated = [AuraDesktopWindow]::SetForegroundWindow($handle)',
    'if (-not $activated) { $shell = New-Object -ComObject WScript.Shell; $activated = $shell.AppActivate($process.Id) }',
    'if (-not $activated) { throw \'Windows did not allow Aura to bring that window to the front.\' }',
    `[Console]::WriteLine(${windowHandle})`,
  ].join('; '))
  if (!output) throw new Error('Windows did not confirm which window it brought forward.')
}

async function inspectDesktopWindow(window: DesktopWindow): Promise<DesktopControl[]> {
  const windowHandle = Number.isSafeInteger(window.windowHandle) ? window.windowHandle : 0
  if (windowHandle < 1) throw new Error('Windows returned an invalid window identifier.')
  const script = [
    "$ErrorActionPreference = 'Stop'",
    'Add-Type -AssemblyName UIAutomationClient',
    `$root = [System.Windows.Automation.AutomationElement]::FromHandle([IntPtr]::new([Int64]${windowHandle}))`,
    'if ($null -eq $root) { throw \'Windows did not expose controls for that window.\' }',
    '$walker = [System.Windows.Automation.TreeWalker]::RawViewWalker',
    '$pending = New-Object System.Collections.Stack',
    '$pending.Push([PSCustomObject]@{ node = $root; depth = 0 })',
    '$controls = New-Object System.Collections.Generic.List[object]',
    '$visited = 0',
    'while ($pending.Count -gt 0 -and $visited -lt 1000 -and $controls.Count -lt 80) {',
    '  $entry = $pending.Pop(); $node = $entry.node; $depth = [int]$entry.depth; $visited++',
    '  if ($depth -gt 0) {',
    '    $current = $node.Current; $type = $current.ControlType.ProgrammaticName',
    "    $isNamedAction = $type -match 'Button|TabItem|MenuItem|ComboBox|CheckBox|RadioButton|Hyperlink|ListItem|ToolBar' -and -not [string]::IsNullOrWhiteSpace($current.Name)",
    "    $isLegacyEdit = $current.ClassName -eq 'Edit' -and -not $current.IsPassword -and (-not [string]::IsNullOrWhiteSpace($current.Name) -or -not [string]::IsNullOrWhiteSpace($current.AutomationId))",
    '    if ($isNamedAction -or $isLegacyEdit) {',
    '      $controlType = if ($isLegacyEdit) { \'Edit\' } else { $type.Replace(\'ControlType.\', \'\') }',
    "      $controlName = if ($isLegacyEdit) { '(editable text field)' } elseif (-not [string]::IsNullOrWhiteSpace($current.Name)) { $current.Name.Trim() } else { '(unnamed edit field)' }",
    '      $key = $controlType + "|" + $controlName + "|" + $current.AutomationId',
    '      if (-not $controls.Exists([Predicate[object]]{ param($item) $item.key -eq $key })) { $controls.Add([PSCustomObject]@{ key = $key; name = $controlName; type = $controlType; automationId = $current.AutomationId }) }',
    '    }',
    '  }',
    '  if ($depth -lt 7) {',
    '    $children = New-Object System.Collections.ArrayList; $child = $walker.GetFirstChild($node)',
    '    while ($null -ne $child -and $pending.Count + $children.Count -lt 1000) { [void]$children.Add($child); $child = $walker.GetNextSibling($child) }',
    '    for ($i = $children.Count - 1; $i -ge 0; $i--) { $pending.Push([PSCustomObject]@{ node = $children[$i]; depth = $depth + 1 }) }',
    '  }',
    '}',
    '$controls | ConvertTo-Json -Compress -Depth 4',
  ].join('\n')
  const raw = await runPowerShell(script, 20_000)
  if (!raw) return []
  const parsed: unknown = JSON.parse(raw)
  const entries = Array.isArray(parsed) ? parsed : [parsed]
  return entries.flatMap((entry) => {
    if (!entry || typeof entry !== 'object') return []
    const control = entry as { name?: unknown; type?: unknown; automationId?: unknown }
    return typeof control.name === 'string' && typeof control.type === 'string'
      ? [{ name: control.name, type: control.type, automationId: typeof control.automationId === 'string' ? control.automationId : '' }]
      : []
  })
}

async function activateDesktopControl(
  window: DesktopWindow,
  controlName: string,
  controlType?: string,
): Promise<{ title: string; controlName: string; controlType: string; invoked: boolean; verified: boolean }> {
  const windowHandle = Number.isSafeInteger(window.windowHandle) ? window.windowHandle : 0
  if (windowHandle < 1) throw new Error('Windows returned an invalid window identifier.')
  const windowTitleBase64 = Buffer.from(window.title, 'utf8').toString('base64')
  const controlNameBase64 = Buffer.from(controlName, 'utf8').toString('base64')
  const controlTypeBase64 = Buffer.from(controlType ?? '', 'utf8').toString('base64')
  const script = [
    "$ErrorActionPreference = 'Stop'",
    'Add-Type -AssemblyName UIAutomationClient',
    `$root = [System.Windows.Automation.AutomationElement]::FromHandle([IntPtr]::new([Int64]${windowHandle}))`,
    'if ($null -eq $root) { throw \'Windows did not expose controls for that window.\' }',
    `$windowTitle = [System.Text.Encoding]::UTF8.GetString([Convert]::FromBase64String('${windowTitleBase64}'))`,
    `$controlName = [System.Text.Encoding]::UTF8.GetString([Convert]::FromBase64String('${controlNameBase64}'))`,
    `$requestedType = [System.Text.Encoding]::UTF8.GetString([Convert]::FromBase64String('${controlTypeBase64}'))`,
    '$allowedTypes = @("Button", "MenuItem", "Hyperlink", "TabItem", "ListItem", "CheckBox", "RadioButton")',
    '$walker = [System.Windows.Automation.TreeWalker]::RawViewWalker',
    '$pending = New-Object System.Collections.Stack',
    '$pending.Push([PSCustomObject]@{ node = $root; depth = 0 })',
    '$matches = New-Object System.Collections.ArrayList',
    '$visited = 0',
    'while ($pending.Count -gt 0 -and $visited -lt 1000) {',
    '  $entry = $pending.Pop(); $node = $entry.node; $depth = [int]$entry.depth; $visited++',
    '  if ($depth -gt 0) {',
    '    $current = $node.Current; $type = $current.ControlType.ProgrammaticName.Replace("ControlType.", "")',
    '    if (-not $current.IsOffscreen -and $current.IsEnabled -and $allowedTypes -contains $type -and ($requestedType -eq "" -or $requestedType -ceq $type) -and $current.Name -ceq $controlName) { [void]$matches.Add($node) }',
    '  }',
    '  if ($depth -lt 10) {',
    '    $children = New-Object System.Collections.ArrayList; $child = $walker.GetFirstChild($node)',
    '    while ($null -ne $child -and $pending.Count + $children.Count -lt 1000) { [void]$children.Add($child); $child = $walker.GetNextSibling($child) }',
    '    for ($i = $children.Count - 1; $i -ge 0; $i--) { $pending.Push([PSCustomObject]@{ node = $children[$i]; depth = $depth + 1 }) }',
    '  }',
    '}',
    'if ($matches.Count -eq 0) { throw \'Windows did not find an enabled, visible control with that exact name.\' }',
    'if ($matches.Count -gt 1) { throw \'More than one control has that name; provide its exact control type.\' }',
    '$target = $matches[0]; $current = $target.Current; $type = $current.ControlType.ProgrammaticName.Replace("ControlType.", ""); $verified = $false',
    'if ($type -eq "CheckBox") {',
    '  $before = $target.GetCurrentPattern([System.Windows.Automation.TogglePattern]::Pattern).Current.ToggleState',
    '  $target.GetCurrentPattern([System.Windows.Automation.TogglePattern]::Pattern).Toggle()',
    '  $after = $target.GetCurrentPattern([System.Windows.Automation.TogglePattern]::Pattern).Current.ToggleState; $verified = $before -ne $after',
    '} elseif ($type -eq "RadioButton" -or $type -eq "TabItem" -or $type -eq "ListItem") {',
    '  $target.GetCurrentPattern([System.Windows.Automation.SelectionItemPattern]::Pattern).Select()',
    '  $verified = $target.GetCurrentPattern([System.Windows.Automation.SelectionItemPattern]::Pattern).Current.IsSelected',
    '} else {',
    '  $target.GetCurrentPattern([System.Windows.Automation.InvokePattern]::Pattern).Invoke()',
    '}',
    '@{ title = $windowTitle; controlName = $current.Name; controlType = $type; invoked = $true; verified = $verified } | ConvertTo-Json -Compress -Depth 3',
  ].join('\n')
  const raw = await runPowerShell(script, 20_000)
  if (!raw) throw new Error('Windows did not confirm that the named control was activated.')
  const parsed: unknown = JSON.parse(raw)
  if (!parsed || typeof parsed !== 'object') throw new Error('Windows did not confirm that the named control was activated.')
  const result = parsed as { title?: unknown; controlName?: unknown; controlType?: unknown; invoked?: unknown; verified?: unknown }
  if (result.invoked !== true || typeof result.title !== 'string' || typeof result.controlName !== 'string' || typeof result.controlType !== 'string' || typeof result.verified !== 'boolean') {
    throw new Error('Windows did not confirm that the named control was activated.')
  }
  return { title: result.title, controlName: result.controlName, controlType: result.controlType, invoked: true, verified: result.verified }
}

async function readVisibleWindowText(window: DesktopWindow): Promise<DesktopWindowText> {
  const windowHandle = Number.isSafeInteger(window.windowHandle) ? window.windowHandle : 0
  if (windowHandle < 1) throw new Error('Windows returned an invalid window identifier.')
  const script = [
    "$ErrorActionPreference = 'Stop'",
    'Add-Type -AssemblyName UIAutomationClient',
    `$root = [System.Windows.Automation.AutomationElement]::FromHandle([IntPtr]::new([Int64]${windowHandle}))`,
    'if ($null -eq $root) { throw \'Windows did not expose controls for that window.\' }',
    '$walker = [System.Windows.Automation.TreeWalker]::RawViewWalker',
    '$pending = New-Object System.Collections.Stack',
    '$pending.Push([PSCustomObject]@{ node = $root; depth = 0 })',
    '$parts = New-Object System.Collections.Generic.List[string]',
    '$total = 0; $truncated = $false',
    'while ($pending.Count -gt 0 -and $total -lt 10000) {',
    '  $entry = $pending.Pop(); $node = $entry.node; $depth = [int]$entry.depth',
    '  if ($depth -gt 0) {',
    '    $current = $node.Current; $type = $current.ControlType.ProgrammaticName',
    '    if (-not $current.IsOffscreen -and $type -match \'ControlType\.(Text|Document)\') {',
    '      $value = $current.Name',
    '      if (-not [string]::IsNullOrWhiteSpace($value) -and -not $parts.Contains($value.Trim())) { $parts.Add($value.Trim()); $total += $value.Trim().Length }',
    '      try {',
    '        $pattern = $node.GetCurrentPattern([System.Windows.Automation.TextPattern]::Pattern)',
    '        foreach ($range in $pattern.GetVisibleRanges()) {',
    '          $remaining = [Math]::Max(1, 10000 - $total); $visibleText = $range.GetText($remaining).Trim()',
    '          if (-not [string]::IsNullOrWhiteSpace($visibleText) -and -not $parts.Contains($visibleText)) { $parts.Add($visibleText); $total += $visibleText.Length }',
    '          if ($total -ge 10000) { $truncated = $true; break }',
    '        }',
    '      } catch { }',
    '    }',
    '  }',
    '  if ($depth -lt 8) {',
    '    $children = New-Object System.Collections.ArrayList; $child = $walker.GetFirstChild($node)',
    '    while ($null -ne $child -and $pending.Count + $children.Count -lt 400) { [void]$children.Add($child); $child = $walker.GetNextSibling($child) }',
    '    for ($i = $children.Count - 1; $i -ge 0; $i--) { $pending.Push([PSCustomObject]@{ node = $children[$i]; depth = $depth + 1 }) }',
    '  }',
    '}',
    'if ($pending.Count -gt 0 -and $total -ge 10000) { $truncated = $true }',
    '$result = @{ text = (($parts -join "`n").Trim()); truncated = $truncated }',
    '$result | ConvertTo-Json -Compress -Depth 3',
  ].join('\n')
  const raw = await runPowerShell(script, 20_000)
  if (!raw) return { text: '', truncated: false }
  const parsed: unknown = JSON.parse(raw)
  if (!parsed || typeof parsed !== 'object') return { text: '', truncated: false }
  const result = parsed as { text?: unknown; truncated?: unknown }
  return {
    text: typeof result.text === 'string' ? result.text.slice(0, 10_000) : '',
    truncated: result.truncated === true,
  }
}

async function fillDesktopTextField(window: DesktopWindow, fieldName: string, text: string): Promise<{ title: string; fieldName: string; characterCount: number }> {
  const windowHandle = Number.isSafeInteger(window.windowHandle) ? window.windowHandle : 0
  if (windowHandle < 1) throw new Error('Windows returned an invalid window identifier.')
  // User-provided strings are base64 encoded before they enter the PowerShell program.
  const windowTitleBase64 = Buffer.from(window.title, 'utf8').toString('base64')
  const fieldNameBase64 = Buffer.from(fieldName, 'utf8').toString('base64')
  const textBase64 = Buffer.from(text, 'utf8').toString('base64')
  const script = [
    "$ErrorActionPreference = 'Stop'",
    'Add-Type -AssemblyName UIAutomationClient',
    `$root = [System.Windows.Automation.AutomationElement]::FromHandle([IntPtr]::new([Int64]${windowHandle}))`,
    'if ($null -eq $root) { throw \'Windows did not expose controls for that window.\' }',
    `$windowTitle = [System.Text.Encoding]::UTF8.GetString([Convert]::FromBase64String('${windowTitleBase64}'))`,
    `$fieldName = [System.Text.Encoding]::UTF8.GetString([Convert]::FromBase64String('${fieldNameBase64}'))`,
    `$value = [System.Text.Encoding]::UTF8.GetString([Convert]::FromBase64String('${textBase64}'))`,
    '$walker = [System.Windows.Automation.TreeWalker]::RawViewWalker',
    '$pending = New-Object System.Collections.Stack',
    '$pending.Push([PSCustomObject]@{ node = $root; depth = 0 })',
    '$matches = New-Object System.Collections.ArrayList',
    '$visited = 0',
    'while ($pending.Count -gt 0 -and $visited -lt 1000) {',
    '  $entry = $pending.Pop(); $node = $entry.node; $depth = [int]$entry.depth; $visited++',
    '  if ($depth -gt 0) {',
    '    $current = $node.Current',
    "    $isTextEntry = $current.ControlType -eq [System.Windows.Automation.ControlType]::Edit -or $current.ClassName -eq 'Edit'",
    '    if ($isTextEntry -and -not $current.IsOffscreen -and ($current.Name -ceq $fieldName -or $current.AutomationId -ceq $fieldName)) { [void]$matches.Add($node) }',
    '  }',
    '  if ($depth -lt 10) {',
    '    $children = New-Object System.Collections.ArrayList; $child = $walker.GetFirstChild($node)',
    '    while ($null -ne $child -and $pending.Count + $children.Count -lt 1000) { [void]$children.Add($child); $child = $walker.GetNextSibling($child) }',
    '    for ($i = $children.Count - 1; $i -ge 0; $i--) { $pending.Push([PSCustomObject]@{ node = $children[$i]; depth = $depth + 1 }) }',
    '  }',
    '}',
    'if ($matches.Count -eq 0) { throw \'Windows did not find an editable field with that exact name.\' }',
    'if ($matches.Count -gt 1) { throw \'More than one editable text field has that name; use a more specific name.\' }',
    '$target = $matches[0]; $current = $target.Current',
    'if ($current.IsPassword) { throw \'Aura will not type into password fields.\' }',
    'if (-not $current.IsEnabled) { throw \'Windows did not expose a writable text control for that field.\' }',
    'try { $pattern = $target.GetCurrentPattern([System.Windows.Automation.ValuePattern]::Pattern) } catch { throw \'Windows did not expose a writable text control for that field.\' }',
    'if ($pattern.Current.IsReadOnly) { throw \'The named field is read-only.\' }',
    'try { $pattern.SetValue($value) } catch { throw \'Windows did not expose a writable text control for that field.\' }',
    'if ($pattern.Current.Value -cne $value) { throw \'Windows did not confirm the exact text in the field.\' }',
    '@{ title = $windowTitle; fieldName = $fieldName; characterCount = $value.Length; filled = $true; verified = $true } | ConvertTo-Json -Compress -Depth 3',
  ].join('\n')
  const raw = await runPowerShell(script, 20_000)
  if (!raw) throw new Error('Windows did not confirm that the text field was filled.')
  const parsed: unknown = JSON.parse(raw)
  if (!parsed || typeof parsed !== 'object') throw new Error('Windows did not confirm that the text field was filled.')
  const result = parsed as { title?: unknown; fieldName?: unknown; characterCount?: unknown; filled?: unknown; verified?: unknown }
  if (result.filled !== true || result.verified !== true || typeof result.title !== 'string' || typeof result.fieldName !== 'string' || typeof result.characterCount !== 'number') {
    throw new Error('Windows did not confirm that the text field was filled.')
  }
  return { title: result.title, fieldName: result.fieldName, characterCount: result.characterCount }
}

function launchStartMenuEntry(appId: string): Promise<void> {
  const appFolderId = startMenuAppFolderTarget(appId)
  const normalizedId = path.win32.normalize(appId)
  const allowedStartMenuRoots = [
    process.env.ProgramData && path.win32.join(process.env.ProgramData, 'Microsoft', 'Windows', 'Start Menu', 'Programs'),
    process.env.APPDATA && path.win32.join(process.env.APPDATA, 'Microsoft', 'Windows', 'Start Menu', 'Programs'),
  ].filter((root): root is string => Boolean(root))
  const isStartMenuShortcut = path.win32.isAbsolute(normalizedId) && path.win32.extname(normalizedId).toLowerCase() === '.lnk' &&
    allowedStartMenuRoots.some((root) => {
      const relative = path.win32.relative(root, normalizedId)
      return relative !== '' && relative !== '..' && !relative.startsWith(`..${path.win32.sep}`) && !path.win32.isAbsolute(relative)
    })
  const target = appFolderId ?? (isStartMenuShortcut ? normalizedId : null)
  if (!target) return Promise.reject(new Error('Windows listed this app, but Aura could not safely launch its Start menu entry.'))

  return new Promise((resolve, reject) => {
    const child = spawn('explorer.exe', [target], { detached: true, stdio: 'ignore', windowsHide: true, shell: false })
    child.once('error', reject)
    child.once('spawn', () => {
      child.unref()
      resolve()
    })
  })
}

function launchWebsiteInDefaultBrowser(url: URL): Promise<void> {
  return new Promise((resolve, reject) => {
    const child = spawn('explorer.exe', [url.toString()], { detached: true, stdio: 'ignore', windowsHide: true, shell: false })
    child.once('error', reject)
    child.once('spawn', () => {
      child.unref()
      resolve()
    })
  })
}

async function handleWindowsControlGet(request: Request) {
  if (new URL(request.url).searchParams.get('status') === 'phone-pairing') {
    if (!localRequestAllowed(request)) return Response.json({ error: 'Pairing status can only be checked in Aura on this PC.' }, { status: 403 })
    return Response.json({ phonePaired: Boolean(phonePairingState.token) }, { headers: { 'Cache-Control': 'no-store' } })
  }
  if (!phoneRequestAllowed(request)) {
    return Response.json({ error: 'This PC has not paired with the phone. Open Aura on the PC and pair it in the agent setup.' }, { status: 403 })
  }
  if (process.platform !== 'win32') {
    return Response.json({ error: 'Windows app control is available only on a Windows PC.' }, { status: 501 })
  }

  try {
    const [apps, windows, savedOllamaModels] = await Promise.all([
      getStartMenuApps(),
      getOpenWindows(),
      listSavedOllamaModels(),
    ])
    return Response.json({
      apps: apps.map(({ name }) => name).sort((a, b) => a.localeCompare(b)),
      windows: windows.map(({ title, processName }) => ({ title, processName })),
      savedOllamaModels,
      phonePaired: Boolean(phonePairingState.token),
    }, { headers: { 'Cache-Control': 'no-store' } })
  } catch {
    return Response.json({ error: 'Aura could not read the Windows Start menu app list.' }, { status: 503 })
  }
}

async function handleWindowsControlPost(request: Request) {
  if (!phoneRequestAllowed(request)) {
    return Response.json({ error: 'This PC has not paired with the phone. Open Aura on the PC and pair it in the agent setup.' }, { status: 403 })
  }
  if (process.platform !== 'win32') {
    return Response.json({ error: 'Windows app control is available only on a Windows PC.' }, { status: 501 })
  }

  let payload: unknown
  try {
    payload = await request.json()
  } catch {
    return Response.json({ error: 'Choose a Windows desktop action and provide its window or app name.' }, { status: 400 })
  }
  const body = payload && typeof payload === 'object' ? payload as {
    action?: unknown
    appName?: unknown
    windowTitle?: unknown
    controlName?: unknown
    controlType?: unknown
    confirmedSensitiveAction?: unknown
    url?: unknown
    folder?: unknown
    query?: unknown
    relativePath?: unknown
    fieldName?: unknown
    text?: unknown
  } : {}
  const action = body.action === undefined ? 'open_app' : body.action
  if (action === 'revoke_phone') {
    if (!localRequestAllowed(request)) return Response.json({ error: 'Pairing can only be changed from Aura on this PC.' }, { status: 403 })
    phonePairingState.token = null
    await closePhoneAgentListeners()
    return Response.json({ revoked: true, message: 'Android phone pairing was removed.' }, { headers: { 'Cache-Control': 'no-store' } })
  }
  if (action === 'pair_phone') {
    if (!localRequestAllowed(request)) return Response.json({ error: 'Pairing can only be started from Aura on this PC.' }, { status: 403 })
    const addresses = getPrivateLanAddresses()
    if (!addresses.length) {
      return Response.json({ error: 'Aura could not find a private Wi-Fi address for this PC. Connect the PC to the same network as the phone and try again.' }, { status: 503 })
    }
    phonePairingState.token = randomBytes(32).toString('base64url')
    try {
      await ensurePhoneAgentListeners(addresses)
    } catch (error) {
      phonePairingState.token = null
      return Response.json({ error: error instanceof Error ? error.message : 'Aura could not start the private phone connection.' }, { status: 503 })
    }
    return Response.json({
      token: phonePairingState.token,
      addresses,
      port: PHONE_AGENT_PORT,
      message: 'Enter this pairing code in the Android app. It stays valid while Aura runs on the PC and grants app/window actions plus the ability to manually start Aura’s local Ollama helper from Android Settings.',
    }, { headers: { 'Cache-Control': 'no-store' } })
  }
  if (action === 'start_ollama_helper') {
    const result = await startPhoneOllamaHelper()
    if (!result.ok) return Response.json({ error: result.error }, { status: result.status })
    return Response.json({
      started: result.started,
      alreadyRunning: result.alreadyRunning,
      ready: result.ready,
      host: result.host,
      port: result.port,
    }, { headers: { 'Cache-Control': 'no-store' } })
  }
  if (action === 'list_windows') {
    try {
      const windows = await getOpenWindows()
      // Window handles are implementation details used by later, server-side
      // UI Automation calls. Keep them out of the browser and paired-phone API.
      return Response.json({
        windows: windows.map(({ title, processName, processId }) => ({ title, processName, processId })),
      }, { headers: { 'Cache-Control': 'no-store' } })
    } catch {
      return Response.json({ error: 'Aura could not read the open Windows desktop windows.' }, { status: 503 })
    }
  }

  if (action === 'activate_control') {
    const target = validateDesktopControlTarget(body)
    if (!target.ok) return Response.json({ error: target.error }, { status: 400 })
    if (isSensitiveDesktopControl(target.value.controlName) && body.confirmedSensitiveAction !== true) {
      return Response.json({ error: 'A separate user confirmation is required before activating this consequential control.' }, { status: 409 })
    }
    try {
      const windows = await getOpenWindows()
      const requested = target.value.windowTitle.toLocaleLowerCase()
      const exact = windows.filter((window) => window.title.toLocaleLowerCase() === requested)
      const matches = exact.length ? exact : windows.filter((window) => window.title.toLocaleLowerCase().includes(requested))
      if (matches.length === 0) return Response.json({ error: `Aura could not find an open window named “${target.value.windowTitle}”.` }, { status: 404 })
      if (matches.length > 1) return Response.json({ error: 'More than one window matches. Use its full title.' }, { status: 409 })
      const result = await activateDesktopControl(matches[0], target.value.controlName, target.value.controlType)
      return Response.json({ ...result, message: result.verified
        ? `Aura activated “${result.controlName}” in ${result.title}, and Windows confirmed the control state.`
        : `Aura invoked “${result.controlName}” in ${result.title}. The app's resulting action has not been independently verified.` }, { headers: { 'Cache-Control': 'no-store' } })
    } catch (error) {
      return Response.json({ error: error instanceof Error ? error.message : 'Windows could not activate that control.' }, { status: 503 })
    }
  }

  if (action === 'open_website') {
    const url = parseSafeWebsiteUrl(body.url)
    if (!url) {
      return Response.json({ error: 'Provide a valid http or https website address without saved credentials.' }, { status: 400 })
    }
    try {
      await launchWebsiteInDefaultBrowser(url)
      return Response.json({ opened: true, host: url.host })
    } catch {
      return Response.json({ error: 'Windows could not open that website in the default browser.' }, { status: 503 })
    }
  }

  if (action === 'search_files') {
    const folder = normalizeUserFileScope(body.folder)
    if (!folder || typeof body.query !== 'string' || body.query.trim().length > 120 || /[\u0000-\u001f]/.test(body.query)) {
      return Response.json({ error: 'Choose a user folder and a search phrase under 120 characters.' }, { status: 400 })
    }
    try {
      const result = await searchUserFiles(folder as UserFileScope, body.query)
      return Response.json(result, { headers: { 'Cache-Control': 'no-store' } })
    } catch (error) {
      return Response.json({ error: error instanceof Error ? error.message : 'Aura could not search that user folder.' }, { status: 503 })
    }
  }

  if (action === 'open_file') {
    const folder = normalizeUserFileScope(body.folder)
    if (!folder || typeof body.relativePath !== 'string' || !body.relativePath.trim()) {
      return Response.json({ error: 'Choose a user folder and a file path from that folder.' }, { status: 400 })
    }
    try {
      let selectedFolder = folder
      let relativePath = body.relativePath
      if (folder === 'all' || !/[\\/]/.test(relativePath)) {
        const matches = await searchUserFiles(folder, relativePath)
        const exact = matches.files.filter((file) =>
          file.name.toLocaleLowerCase() === relativePath.toLocaleLowerCase() ||
          file.relativePath.toLocaleLowerCase() === relativePath.toLocaleLowerCase(),
        )
        if (exact.length === 0) return Response.json({ error: 'Aura could not find that exact file in the selected folder.' }, { status: 404 })
        if (exact.length > 1 || matches.truncated) {
          return Response.json({ error: 'More than one matching file may exist. Search a specific folder, then provide its relative path.' }, { status: 409 })
        }
        selectedFolder = exact[0].folder
        relativePath = exact[0].relativePath
      }
      const openedPath = await openUserFile(homedir(), selectedFolder as Exclude<UserFileScope, 'all'>, relativePath)
      // Start-Process returns before the associated app has a visible window.
      // Take one bounded snapshot and report an unverified dispatch honestly
      // instead of repeatedly relaunching or waiting through multiple 15s scans.
      await new Promise((resolve) => setTimeout(resolve, 300))
      const matchingWindow = (await getOpenWindows()).find((window) =>
        fileWindowTitleMatches(window.title, path.basename(openedPath)),
      )
      return Response.json({
        opened: Boolean(matchingWindow),
        launchRequested: true,
        verified: Boolean(matchingWindow),
        folder: selectedFolder,
        relativePath: openedPath,
        windowTitle: matchingWindow?.title,
      }, { headers: { 'Cache-Control': 'no-store' } })
    } catch (error) {
      return Response.json({ error: error instanceof Error ? error.message : 'Windows could not open that file.' }, { status: 503 })
    }
  }

  if (action === 'focus_window' || action === 'inspect_window') {
    const windowTitle = body.windowTitle
    if (typeof windowTitle !== 'string' || !windowTitle.trim() || windowTitle.trim().length > 160 || /[\u0000-\u001f]/.test(windowTitle)) {
      return Response.json({ error: 'Provide a window title under 160 characters.' }, { status: 400 })
    }
    try {
      const windows = await getOpenWindows()
      const requested = windowTitle.trim().toLocaleLowerCase()
      const exact = windows.filter((window) => window.title.toLocaleLowerCase() === requested)
      const matches = exact.length ? exact : windows.filter((window) => window.title.toLocaleLowerCase().includes(requested))
      if (matches.length === 0) return Response.json({ error: `Aura could not find an open window named “${windowTitle.trim()}”.` }, { status: 404 })
      if (matches.length > 1) return Response.json({ error: `More than one window matches. Use its full title: ${matches.slice(0, 5).map((window) => window.title).join(', ')}.` }, { status: 409 })

      const window = matches[0]
      if (action === 'focus_window') {
        await focusDesktopWindow(window)
        return Response.json({ focused: window.title })
      }
      return Response.json({
        title: window.title,
        processName: window.processName,
        controls: await inspectDesktopWindow(window),
        note: 'Read-only inspection. Aura does not read field contents or click controls.',
      }, { headers: { 'Cache-Control': 'no-store' } })
    } catch (error) {
      return Response.json({ error: error instanceof Error ? error.message : 'Windows could not inspect that window.' }, { status: 503 })
    }
  }

  if (action === 'read_visible_text') {
    const windowTitle = body.windowTitle
    if (typeof windowTitle !== 'string' || !windowTitle.trim() || windowTitle.trim().length > 160 || /[\u0000-\u001f]/.test(windowTitle)) {
      return Response.json({ error: 'Provide a window title under 160 characters.' }, { status: 400 })
    }
    try {
      const windows = await getOpenWindows()
      const requested = windowTitle.trim().toLocaleLowerCase()
      const exact = windows.filter((window) => window.title.toLocaleLowerCase() === requested)
      const matches = exact.length ? exact : windows.filter((window) => window.title.toLocaleLowerCase().includes(requested))
      if (matches.length === 0) return Response.json({ error: `Aura could not find an open window named “${windowTitle.trim()}”.` }, { status: 404 })
      if (matches.length > 1) return Response.json({ error: `More than one window matches. Use its full title: ${matches.slice(0, 5).map((window) => window.title).join(', ')}.` }, { status: 409 })

      const window = matches[0]
      const result = await readVisibleWindowText(window)
      return Response.json({ title: window.title, ...result, note: 'Read-only. Password and editable input controls are excluded.' }, { headers: { 'Cache-Control': 'no-store' } })
    } catch (error) {
      return Response.json({ error: error instanceof Error ? error.message : 'Windows could not read visible text from that window.' }, { status: 503 })
    }
  }

  if (action === 'type_into_field') {
    const validation = validateDesktopTextEntry(body)
    if (!validation.ok) return Response.json({ error: validation.error }, { status: 400 })
    try {
      const windows = await getOpenWindows()
      const requested = validation.value.windowTitle.toLocaleLowerCase()
      const exact = windows.filter((window) => window.title.toLocaleLowerCase() === requested)
      const matches = exact.length ? exact : windows.filter((window) => window.title.toLocaleLowerCase().includes(requested))
      if (matches.length === 0) return Response.json({ error: `Aura could not find an open window named “${validation.value.windowTitle}”.` }, { status: 404 })
      if (matches.length > 1) return Response.json({ error: `More than one window matches. Use its full title: ${matches.slice(0, 5).map((window) => window.title).join(', ')}.` }, { status: 409 })
      const result = await fillDesktopTextField(matches[0], validation.value.fieldName, validation.value.text)
      return Response.json({ ...result, filled: true, verified: true, submitted: false, message: `Entered and verified ${result.characterCount} characters in “${result.fieldName}” in ${result.title}. No button was clicked and nothing was submitted.` }, { headers: { 'Cache-Control': 'no-store' } })
    } catch (error) {
      return Response.json({ error: error instanceof Error ? error.message : 'Windows could not fill that text field.' }, { status: 503 })
    }
  }

  if (action !== 'open_app') return Response.json({ error: 'Choose a supported Windows action.' }, { status: 400 })
  const appName = body.appName
  if (typeof appName !== 'string' || !appName.trim() || appName.trim().length > 100 || /[\u0000-\u001f]/.test(appName)) {
    return Response.json({ error: 'Enter the name of one Windows Start menu app to open.' }, { status: 400 })
  }

  try {
    const apps = await getStartMenuApps()
    const requested = appName.trim().toLocaleLowerCase()
    const exact = apps.filter((app) => app.name.toLocaleLowerCase() === requested)
    const matches = exact.length ? exact : apps.filter((app) => app.name.toLocaleLowerCase().includes(requested))
    if (matches.length === 0) {
      return Response.json({ error: `Aura could not find a Start menu app named “${appName.trim()}”.` }, { status: 404 })
    }
    if (matches.length > 1) {
      return Response.json({ error: `More than one app matches. Say its full name: ${matches.slice(0, 5).map((app) => app.name).join(', ')}.` }, { status: 409 })
    }

    await launchStartMenuEntry(matches[0].appId)
    return Response.json({ opened: matches[0].name })
  } catch (error) {
    return Response.json({ error: error instanceof Error ? error.message : 'Windows could not open that app.' }, { status: 503 })
  }
}

export async function GET(request: Request) {
  return handleWindowsControlGet(request)
}

export async function POST(request: Request) {
  return handleWindowsControlPost(request)
}

phonePairingState.dispatch = (request) => request.method === 'POST'
  ? handleWindowsControlPost(request)
  : handleWindowsControlGet(request)
