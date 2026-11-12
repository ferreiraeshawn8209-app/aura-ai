export const runtime = 'nodejs'
export const dynamic = 'force-dynamic'

const FUNCTION_PATH = '/functions/v1/aura-song-request-feed'
const MAX_RESPONSE_BYTES = 512 * 1024
const REQUEST_TIMEOUT_MS = 12_000

type QrRequest = {
  id: string
  songTitle: string
  artist: string
  createdAt: string
  cursor: string
  guestName: string | null
  message: string | null
}

function isLocalPageRequest(request: Request) {
  const origin = request.headers.get('origin')
  if (!origin) return false
  try {
    const originUrl = new URL(origin)
    const hostname = originUrl.hostname.replace(/^\[|\]$/g, '').toLowerCase()
    const loopback = hostname === 'localhost' || hostname === '127.0.0.1' || hostname === '::1'
    return loopback && (originUrl.protocol === 'http:' || originUrl.protocol === 'https:')
  } catch {
    return false
  }
}

function textField(value: unknown, maxLength: number) {
  return typeof value === 'string' ? value.slice(0, maxLength) : ''
}

function normalizeRequest(value: unknown): QrRequest | null {
  if (!value || typeof value !== 'object' || Array.isArray(value)) return null
  const row = value as Record<string, unknown>
  const id = textField(row.id ?? row.request_id, 100)
  const songTitle = textField(row.songTitle ?? row.song_title ?? row.title, 200).trim()
  const artist = textField(row.artist, 200).trim()
  const createdAt = textField(row.createdAt ?? row.created_at, 80)
  if (!id || !songTitle || !artist || !createdAt) return null
  const cursor = textField(row.cursor, 1024) || `${createdAt}::${id}`
  return {
    id,
    songTitle,
    artist,
    createdAt,
    cursor,
    guestName: textField(row.guestName ?? row.guest_name, 120) || null,
    message: textField(row.message, 300) || null,
  }
}

export async function POST(request: Request) {
  if (!isLocalPageRequest(request)) {
    return Response.json({ error: 'The QR request feed can only be connected from Aura on this PC.' }, { status: 403 })
  }

  let payload: unknown
  try {
    payload = await request.json()
  } catch {
    return Response.json({ error: 'The QR feed connection details were not valid JSON.' }, { status: 400 })
  }
  if (!payload || typeof payload !== 'object' || Array.isArray(payload)) {
    return Response.json({ error: 'Enter the QR feed URL and its event access token.' }, { status: 400 })
  }

  const input = payload as { endpoint?: unknown; token?: unknown; cursor?: unknown }
  if (typeof input.endpoint !== 'string' || input.endpoint.length > 600 || typeof input.token !== 'string' || input.token.length < 32 || input.token.length > 512) {
    return Response.json({ error: 'Enter a valid Supabase feed URL and event token.' }, { status: 400 })
  }
  if (!/^[A-Za-z0-9._~-]+$/.test(input.token)) {
    return Response.json({ error: 'The event token contains unsupported characters.' }, { status: 400 })
  }
  if (input.cursor !== undefined && (typeof input.cursor !== 'string' || input.cursor.length > 1024)) {
    return Response.json({ error: 'The QR feed cursor is invalid.' }, { status: 400 })
  }

  let endpoint: URL
  try {
    endpoint = new URL(input.endpoint)
  } catch {
    return Response.json({ error: 'Use the full HTTPS Supabase feed URL.' }, { status: 400 })
  }
  if (
    endpoint.protocol !== 'https:' ||
    !/^[a-z0-9]{20}\.supabase\.co$/i.test(endpoint.hostname) ||
    endpoint.port || endpoint.username || endpoint.password || endpoint.pathname !== FUNCTION_PATH ||
    endpoint.search || endpoint.hash
  ) {
    return Response.json({ error: 'The feed URL must be the Aura song feed on a Supabase project.' }, { status: 400 })
  }
  if (typeof input.cursor === 'string' && input.cursor) endpoint.searchParams.set('cursor', input.cursor)
  endpoint.searchParams.set('limit', '50')

  try {
    const upstream = await fetch(endpoint, {
      method: 'GET',
      headers: { Accept: 'application/json', Authorization: `Bearer ${input.token}` },
      cache: 'no-store',
      redirect: 'error',
      signal: AbortSignal.timeout(REQUEST_TIMEOUT_MS),
    })
    const declaredLength = Number(upstream.headers.get('content-length') ?? 0)
    if (declaredLength > MAX_RESPONSE_BYTES) {
      return Response.json({ error: 'The QR feed response was too large to process.' }, { status: 502, headers: { 'Cache-Control': 'no-store' } })
    }
    const body = await upstream.text()
    if (new TextEncoder().encode(body).byteLength > MAX_RESPONSE_BYTES) {
      return Response.json({ error: 'The QR feed response was too large to process.' }, { status: 502, headers: { 'Cache-Control': 'no-store' } })
    }
    let result: unknown
    try {
      result = JSON.parse(body)
    } catch {
      return Response.json({ error: 'The QR feed returned an unreadable response.' }, { status: 502, headers: { 'Cache-Control': 'no-store' } })
    }
    if (!upstream.ok) {
      const status = upstream.status === 401 || upstream.status === 403 || upstream.status === 429 ? upstream.status : 502
      const message = status === 401 || status === 403
        ? 'The QR feed rejected this event token. Check it in BeatKulture and reconnect.'
        : status === 429
          ? 'The QR feed is receiving too many checks. Aura will retry on the next poll.'
          : 'The BeatKulture QR feed could not complete the request.'
      return Response.json({ error: message }, { status, headers: { 'Cache-Control': 'no-store' } })
    }

    const root = result && typeof result === 'object' && !Array.isArray(result) ? result as Record<string, unknown> : {}
    const nested = root.data && typeof root.data === 'object' && !Array.isArray(root.data) ? root.data as Record<string, unknown> : {}
    const eventValue = root.event ?? nested.event
    const rawRequests = root.requests ?? root.eligible_requests ?? nested.requests ?? nested.eligible_requests
    const event = eventValue && typeof eventValue === 'object' && !Array.isArray(eventValue)
      ? eventValue as Record<string, unknown>
      : null
    const requests = Array.isArray(rawRequests) ? rawRequests.map(normalizeRequest).filter((item): item is QrRequest => item !== null) : []
    const nextCursor = textField(root.nextCursor ?? root.next_cursor ?? nested.nextCursor ?? nested.next_cursor, 1024) || null
    const requestsOpenValue = event?.requestsOpen ?? event?.requests_open

    return Response.json({
      event: event ? {
        id: textField(event.id, 100),
        name: textField(event.name, 160),
        requestsOpen: typeof requestsOpenValue === 'boolean' ? requestsOpenValue : null,
      } : null,
      requests,
      nextCursor,
      hasMore: Boolean(root.hasMore ?? root.has_more ?? nested.hasMore ?? nested.has_more),
    }, { headers: { 'Cache-Control': 'no-store' } })
  } catch (error) {
    const message = error instanceof DOMException && error.name === 'TimeoutError'
      ? 'The BeatKulture QR feed timed out. Aura will retry on the next poll.'
      : 'Aura could not reach the BeatKulture QR feed. Check the internet connection and feed URL.'
    return Response.json({ error: message }, { status: 502, headers: { 'Cache-Control': 'no-store' } })
  }
}
