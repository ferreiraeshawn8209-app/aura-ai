import { execFile } from 'node:child_process'
import { access } from 'node:fs/promises'
import { resolve } from 'node:path'
import { isLocalOllamaRequest } from '../base-url'

export const runtime = 'nodejs'

const RULE_NAME = 'Aura T1000 Ollama (Private LAN 11435)'

type PowerShellResult = { output: string; exitCode: number }

function runPowerShell(args: string[], timeoutMs = 12_000): Promise<PowerShellResult> {
  return new Promise((resolveResult, rejectResult) => {
    execFile(
      'powershell.exe',
      args,
      {
        cwd: process.cwd(),
        timeout: timeoutMs,
        maxBuffer: 16 * 1024,
        encoding: 'utf8',
        windowsHide: false,
      },
      (error, stdout, stderr) => {
        const output = `${String(stdout)}\n${String(stderr)}`.trim()
        if (error && !output) {
          rejectResult(error)
          return
        }
        resolveResult({ output, exitCode: error ? Number(error.code) || 1 : 0 })
      },
    )
  })
}

export async function GET(request: Request) {
  if (!isLocalOllamaRequest(request)) {
    return Response.json({ error: 'Firewall status is available only from Aura on this PC.' }, { status: 403 })
  }
  if (process.platform !== 'win32') {
    return Response.json({ configured: false, supported: false }, { headers: { 'Cache-Control': 'no-store' } })
  }

  const command = [
    `$rule = Get-NetFirewallRule -DisplayName '${RULE_NAME}' -ErrorAction SilentlyContinue | Where-Object { $_.Enabled -eq 'True' -and $_.Direction -eq 'Inbound' -and $_.Action -eq 'Allow' -and $_.Profile.ToString() -match 'Private' } | Select-Object -First 1`,
    '@{ configured = [bool]$rule } | ConvertTo-Json -Compress',
  ].join('; ')

  try {
    const result = await runPowerShell(['-NoLogo', '-NoProfile', '-Command', command])
    const json = result.output.split(/\r?\n/).filter(Boolean).at(-1) ?? '{}'
    const status = JSON.parse(json) as { configured?: unknown }
    return Response.json(
      { configured: status.configured === true, supported: true },
      { headers: { 'Cache-Control': 'no-store' } },
    )
  } catch {
    return Response.json({ error: 'Aura could not check the private Wi-Fi firewall rule.' }, { status: 500 })
  }
}

export async function POST(request: Request) {
  if (!isLocalOllamaRequest(request, true)) {
    return Response.json({ error: 'Set up phone access from Aura on this PC.' }, { status: 403 })
  }
  if (process.platform !== 'win32') {
    return Response.json({ error: 'Phone firewall setup is available in the Windows app.' }, { status: 501 })
  }

  const scriptPath = resolve(process.cwd(), 'allow_phone_ollama_firewall.ps1')
  try {
    await access(scriptPath)
  } catch {
    return Response.json({ error: 'Aura could not find its private Wi-Fi firewall helper.' }, { status: 500 })
  }

  try {
    const result = await runPowerShell([
      '-NoLogo',
      '-NoProfile',
      '-ExecutionPolicy',
      'Bypass',
      '-File',
      scriptPath,
      '-NoPause',
    ])
    if (result.output.includes('Approve the Windows administrator prompt')) {
      return Response.json({
        requested: true,
        needsApproval: true,
        message: 'Approve the Windows administrator prompt. Aura will check the rule for a few seconds.',
      }, { headers: { 'Cache-Control': 'no-store' } })
    }
    if (/phone access is allowed on Private Wi-Fi only/i.test(result.output)) {
      return Response.json({
        requested: true,
        configured: true,
        message: 'Phone access is allowed on this PC’s Private Wi-Fi for devices on the local subnet.',
      }, { headers: { 'Cache-Control': 'no-store' } })
    }
    const detail = result.output.match(/Firewall setup stopped:\s*([^\r\n]+)/i)?.[1]
    return Response.json(
      { error: detail ?? 'Windows did not install the phone access rule. Check the current network profile and try again.' },
      { status: result.exitCode === 0 ? 409 : 500 },
    )
  } catch {
    return Response.json({ error: 'Windows could not open the private Wi-Fi firewall setup.' }, { status: 500 })
  }
}
