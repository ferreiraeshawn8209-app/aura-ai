import { createOllamaLanHostCookie, isLocalOllamaRequest } from '../base-url'
import { startPhoneOllamaHelper } from './helper'

export const runtime = 'nodejs'

export async function POST(request: Request) {
  if (!isLocalOllamaRequest(request, true)) {
    return Response.json({ error: 'Starting Ollama is available only from Aura on this PC.' }, { status: 403 })
  }

  const result = await startPhoneOllamaHelper()
  if (!result.ok) return Response.json({ error: result.error }, { status: result.status })

  return Response.json(
    {
      started: result.started,
      alreadyRunning: result.alreadyRunning,
      ready: result.ready,
      host: result.host,
      port: result.port,
    },
    { headers: { 'Cache-Control': 'no-store', 'Set-Cookie': createOllamaLanHostCookie(result.host) } },
  )
}
