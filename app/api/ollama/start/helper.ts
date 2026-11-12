import { execFile, spawn } from 'node:child_process'
import { access } from 'node:fs/promises'
import { resolve } from 'node:path'
import { isPrivateIpv4 } from '../base-url'

export const PHONE_OLLAMA_PORT = 11435

type HelperStartResult =
  | { ok: true; started: boolean; alreadyRunning: boolean; ready: boolean; host: string; port: number }
  | { ok: false; status: number; error: string }

function checkHelper(scriptPath: string) {
  return new Promise<{ output: string; exitCode: number }>((resolveCheck, reject) => {
    execFile(
      'powershell.exe',
      ['-NoLogo', '-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', scriptPath, '-CheckOnly', '-Port', String(PHONE_OLLAMA_PORT)],
      { cwd: process.cwd(), windowsHide: true, timeout: 25_000, maxBuffer: 64 * 1024, encoding: 'utf8' },
      (error, stdout, stderr) => {
        const output = `${String(stdout)}\n${String(stderr)}`.trim()
        if (error && !output) reject(error)
        else resolveCheck({ output, exitCode: error ? Number(error.code) || 1 : 0 })
      },
    )
  })
}

async function isHelperReady(host: string) {
  const controller = new AbortController()
  const timeout = setTimeout(() => controller.abort(), 800)
  try {
    const response = await fetch(`http://${host}:${PHONE_OLLAMA_PORT}/api/tags`, {
      cache: 'no-store',
      signal: controller.signal,
    })
    if (!response.ok) return false
    const payload: unknown = await response.json()
    return Boolean(payload && typeof payload === 'object' && Array.isArray((payload as { models?: unknown }).models))
  } catch {
    return false
  } finally {
    clearTimeout(timeout)
  }
}

async function waitForHelper(host: string) {
  const deadline = Date.now() + 8_000
  while (Date.now() < deadline) {
    if (await isHelperReady(host)) return true
    await new Promise((resolveWait) => setTimeout(resolveWait, 500))
  }
  return false
}

/** Starts only the phone-compatible helper server; it never starts or pulls a model. */
export async function startPhoneOllamaHelper(): Promise<HelperStartResult> {
  if (process.platform !== 'win32') {
    return { ok: false, status: 501, error: 'The local Ollama helper is available only on the Windows app.' }
  }

  const scriptPath = resolve(process.cwd(), 'start_phone_ollama.ps1')
  try {
    await access(scriptPath)
  } catch {
    return { ok: false, status: 500, error: 'Aura could not find its local Ollama helper in the app folder.' }
  }

  let check: { output: string; exitCode: number }
  try {
    check = await checkHelper(scriptPath)
  } catch {
    return { ok: false, status: 500, error: 'Aura could not check the local Ollama setup. Keep Aura open and try again.' }
  }

  const host = check.output.match(/PC Wi-Fi address:\s*((?:\d{1,3}\.){3}\d{1,3})/i)?.[1]
  if (!host || !isPrivateIpv4(host)) {
    return { ok: false, status: 503, error: 'Aura could not find this PC’s private Wi-Fi address. Connect the PC to your home network and try again.' }
  }

  if (/already reachable from the phone network|Ollama is reachable, but it reports no installed models|Ollama is reachable, but its model list could not be read/i.test(check.output)) {
    return { ok: true, started: false, alreadyRunning: true, ready: true, host, port: PHONE_OLLAMA_PORT }
  }

  if (/port 11435 is occupied|running on the PC but is not reachable|running Ollama server exposes none/i.test(check.output)) {
    return { ok: false, status: 409, error: 'Port 11435 is already in use or its Ollama server has the wrong model store. Nothing was changed. Close only that 11435 server, then try again.' }
  }
  if (check.exitCode !== 0) {
    return { ok: false, status: 500, error: 'Aura could not check the local Ollama setup. Nothing was started.' }
  }

  const child = spawn(
    'powershell.exe',
    ['-NoLogo', '-NoProfile', '-NoExit', '-ExecutionPolicy', 'Bypass', '-File', scriptPath, '-Port', String(PHONE_OLLAMA_PORT)],
    { cwd: process.cwd(), detached: true, stdio: 'ignore', windowsHide: false },
  )
  try {
    await new Promise<void>((resolveSpawn, rejectSpawn) => {
      child.once('spawn', resolveSpawn)
      child.once('error', rejectSpawn)
    })
  } catch {
    return { ok: false, status: 500, error: 'Windows could not open the Ollama helper window. Nothing was started.' }
  }
  child.unref()

  return {
    ok: true,
    started: true,
    alreadyRunning: false,
    ready: await waitForHelper(host),
    host,
    port: PHONE_OLLAMA_PORT,
  }
}
