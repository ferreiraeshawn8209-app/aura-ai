import { getOllamaBaseUrl, getOllamaLanHost, isLocalOllamaRequest, parseOllamaPort } from '../base-url'
import { listSavedOllamaModels } from '../saved-models'

export async function GET(request: Request) {
  if (!isLocalOllamaRequest(request)) {
    return Response.json({ error: 'Local model access is available only from Aura on this PC.' }, { status: 403 })
  }

  const requestedPort = new URL(request.url).searchParams.get('port')
  const port = requestedPort === null ? undefined : parseOllamaPort(requestedPort)
  if (requestedPort !== null && port === null) {
    return Response.json({ error: 'Choose Ollama port 11434 or 11435.' }, { status: 400 })
  }
  const selectedPort = port === null ? undefined : port

  try {
    const lanHost = selectedPort === 11435 ? getOllamaLanHost(request) : undefined
    const response = await fetch(`${getOllamaBaseUrl(selectedPort, lanHost)}/api/tags`, {
      cache: 'no-store',
      signal: AbortSignal.timeout(5_000),
    })
    if (!response.ok) {
      return Response.json({ error: `Ollama on port ${selectedPort ?? 11434} returned ${response.status} while listing models.` }, { status: 502 })
    }

    const payload = await response.json() as { models?: Array<{ name?: unknown }> }
    const models = Array.isArray(payload.models)
      ? payload.models.flatMap((entry) => typeof entry.name === 'string' ? [entry.name] : [])
      : []
    const savedModels = models.length === 0 ? await listSavedOllamaModels() : []
    const phoneAddress = selectedPort === 11435 && lanHost
      ? `http://${lanHost}:11435`
      : undefined

    return Response.json({ models, savedModels, serverOnline: true, phoneAddress }, { headers: { 'Cache-Control': 'no-store' } })
  } catch {
    const savedModels = await listSavedOllamaModels()
    if (savedModels.length > 0) {
      return Response.json({ models: [], savedModels, serverOnline: false }, { headers: { 'Cache-Control': 'no-store' } })
    }
    return Response.json({ error: `Ollama is not responding on port ${selectedPort ?? 11434} on this PC. Check that the server is running there.` }, { status: 503 })
  }
}
