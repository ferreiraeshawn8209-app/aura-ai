import { realpath, stat } from 'node:fs/promises'
import path from 'node:path'

type VirtualDjAction =
  | 'test_connection'
  | 'start_automix'
  | 'stop_automix'
  | 'skip_track'
  | 'pause'
  | 'resume'
  | 'mix_now'
  | 'queue_selected_tracks'
  | 'queue_request_track'

type VirtualDjRequest = { action: VirtualDjAction; port: number; password?: string; musicRoot?: string; trackPath?: string }

class TrackSelectionError extends Error {}

function privateClientRequest(request: Request) {
  const url = new URL(request.url)
  const host = request.headers.get('host')
  if (!host) return false
  const forwardedProtocol = request.headers.get('x-forwarded-proto')?.split(',')[0]?.trim()
  const protocol = forwardedProtocol || url.protocol.replace(/:$/, '')
  const origin = request.headers.get('origin')
  const fetchSite = request.headers.get('sec-fetch-site')
  const hostname = url.hostname.replace(/^\[|\]$/g, '').toLowerCase()
  const octets = hostname.split('.').map((part) => Number(part))
  const privateIpv4 = octets.length === 4 && octets.every((part) => Number.isInteger(part) && part >= 0 && part <= 255) && (
    octets[0] === 10 ||
    (octets[0] === 172 && octets[1] >= 16 && octets[1] <= 31) ||
    (octets[0] === 192 && octets[1] === 168) ||
    octets[0] === 127
  )
  const localHost = hostname === 'localhost' || hostname === '::1' || privateIpv4

  return localHost &&
    (!origin || origin === `${protocol}://${host}`) &&
    (!fetchSite || fetchSite === 'same-origin' || fetchSite === 'none')
}

function localDesktopRequest(request: Request) {
  const hostname = new URL(request.url).hostname.replace(/^\[|\]$/g, '').toLowerCase()
  return hostname === 'localhost' || hostname === '127.0.0.1' || hostname === '::1'
}

function parseRequest(value: unknown): VirtualDjRequest | null {
  if (!value || typeof value !== 'object') return null
  const body = value as { action?: unknown; port?: unknown; password?: unknown; musicRoot?: unknown; trackPath?: unknown }
  const actions: VirtualDjAction[] = ['test_connection', 'start_automix', 'stop_automix', 'skip_track', 'pause', 'resume', 'mix_now', 'queue_selected_tracks', 'queue_request_track']
  if (typeof body.action !== 'string' || !actions.includes(body.action as VirtualDjAction)) return null
  const port = typeof body.port === 'number' ? body.port : Number(body.port)
  if (!Number.isInteger(port) || port < 1 || port > 65_535) return null
  if (body.password !== undefined && typeof body.password !== 'string') return null
  const password = typeof body.password === 'string' ? body.password : undefined
  if (password && (password.length > 128 || /[\r\n]/.test(password))) return null
  if (body.musicRoot !== undefined && (typeof body.musicRoot !== 'string' || body.musicRoot.length > 1024)) return null
  if (body.trackPath !== undefined && (typeof body.trackPath !== 'string' || body.trackPath.length > 4096)) return null
  return {
    action: body.action as VirtualDjAction,
    port,
    password,
    musicRoot: typeof body.musicRoot === 'string' ? body.musicRoot.trim() : undefined,
    trackPath: typeof body.trackPath === 'string' ? body.trackPath.trim() : undefined,
  }
}

const AUDIO_EXTENSIONS = new Set(['mp3', 'm4a', 'flac', 'wav', 'aac', 'ogg', 'opus', 'wma', 'aiff', 'aif', 'alac', 'mp4'])

async function checkedMusicTrack(musicRoot: string | undefined, trackPath: string | undefined) {
  if (!musicRoot || !trackPath) throw new TrackSelectionError('Set your music folder and choose a matched track first.')
  if (/[\r\n\0"]/.test(trackPath)) throw new TrackSelectionError('That track path contains characters VirtualDJ cannot accept.')

  const rootPath = await realpath(musicRoot)
  const filePath = await realpath(trackPath)
  const rootInfo = await stat(rootPath)
  const fileInfo = await stat(filePath)
  if (!rootInfo.isDirectory() || !fileInfo.isFile()) throw new TrackSelectionError('The selected music folder or track is not available.')

  const relativePath = path.relative(rootPath, filePath)
  if (!relativePath || relativePath === '..' || relativePath.startsWith(`..${path.sep}`) || path.isAbsolute(relativePath)) {
    throw new TrackSelectionError('The selected track must be inside the music folder you entered.')
  }

  const extension = path.extname(filePath).slice(1).toLowerCase()
  if (!AUDIO_EXTENSIONS.has(extension)) throw new TrackSelectionError('The selected file is not a supported audio track.')
  return filePath
}

async function networkControl(port: number, password: string | undefined, endpoint: 'query' | 'execute', script: string) {
  const headers: HeadersInit = { 'Content-Type': 'text/plain; charset=utf-8', Accept: 'text/plain' }
  if (password) headers.Authorization = `Bearer ${password}`
  const response = await fetch(`http://127.0.0.1:${port}/${endpoint}`, {
    method: 'POST',
    headers,
    body: script,
    cache: 'no-store',
    signal: AbortSignal.timeout(6_000),
  })
  if (response.status === 401 || response.status === 403) throw new Error('VirtualDJ rejected the plugin password.')
  if (response.status === 404) throw new Error('VirtualDJ Network Control was not found. Check that the extension is installed and running.')
  if (!response.ok) throw new Error(`VirtualDJ Network Control returned HTTP ${response.status}.`)
  return (await response.text()).trim().slice(0, 500)
}

async function queryBoolean(port: number, password: string | undefined, script: string) {
  const value = await networkControl(port, password, 'query', script)
  if (value.toLowerCase() === 'true') return true
  if (value.toLowerCase() === 'false') return false
  throw new Error(`VirtualDJ returned an unexpected state for “${script}”. Check the Network Control extension.`)
}

async function execute(port: number, password: string | undefined, script: string) {
  const result = await networkControl(port, password, 'execute', script)
  if (result.toLowerCase() === 'false') throw new Error(`VirtualDJ did not accept “${script}”.`)
}

export async function POST(request: Request) {
  if (!privateClientRequest(request)) {
    return Response.json({ error: 'VirtualDJ controls are available only from Aura on this PC or local Wi-Fi.' }, { status: 403 })
  }

  let payload: unknown
  try {
    payload = await request.json()
  } catch {
    return Response.json({ error: 'The VirtualDJ request was not valid JSON.' }, { status: 400 })
  }
  const input = parseRequest(payload)
  if (!input) return Response.json({ error: 'Choose a VirtualDJ action and a valid control port.' }, { status: 400 })
  if (input.action === 'queue_request_track' && !localDesktopRequest(request)) {
    return Response.json({ error: 'Song file paths can be sent to VirtualDJ only from Aura running on this PC.' }, { status: 403 })
  }

  try {
    const { action, port, password } = input
    if (action === 'test_connection') {
      const clock = await networkControl(port, password, 'query', 'get_clock')
      if (!clock) throw new Error('VirtualDJ responded without a clock value. Check that Network Control is running.')
      return Response.json({ message: `Connected to VirtualDJ on this PC. Server clock: ${clock}` })
    }

    if (action === 'start_automix') {
      if (await queryBoolean(port, password, 'automix')) return Response.json({ message: 'VirtualDJ Automix is already running.' })
      await execute(port, password, 'automix')
      if (!(await queryBoolean(port, password, 'automix'))) throw new Error('VirtualDJ did not start Automix. Add tracks to its Automix list and try again.')
      return Response.json({ message: 'Started VirtualDJ Automix using the PC’s Automix list.' })
    }

    if (action === 'stop_automix') {
      if (!(await queryBoolean(port, password, 'automix'))) return Response.json({ message: 'VirtualDJ Automix is already stopped.' })
      await execute(port, password, 'automix')
      if (await queryBoolean(port, password, 'automix')) throw new Error('VirtualDJ did not stop Automix.')
      return Response.json({ message: 'Stopped VirtualDJ Automix.' })
    }

    if (action === 'skip_track') {
      if (!(await queryBoolean(port, password, 'automix'))) throw new Error('Start VirtualDJ Automix before skipping to its next queued track.')
      await execute(port, password, 'automix_skip')
      return Response.json({ message: 'Asked VirtualDJ Automix to skip to its next queued track.' })
    }

    if (action === 'pause' || action === 'resume') {
      const wantsPlaying = action === 'resume'
      const playing = await queryBoolean(port, password, 'play')
      if (playing === wantsPlaying) return Response.json({ message: playing ? 'VirtualDJ is already playing.' : 'VirtualDJ is already paused.' })
      await execute(port, password, wantsPlaying ? 'play' : 'pause')
      if ((await queryBoolean(port, password, 'play')) !== wantsPlaying) {
        throw new Error(wantsPlaying ? 'VirtualDJ did not resume playback.' : 'VirtualDJ did not pause playback.')
      }
      return Response.json({ message: wantsPlaying ? 'Resumed VirtualDJ playback.' : 'Paused VirtualDJ playback.' })
    }

    if (action === 'queue_selected_tracks') {
      await execute(port, password, 'automix_add_next')
      return Response.json({ message: 'Sent the selected VirtualDJ browser tracks to the Automix list. Check its list to confirm the tracks were added.' })
    }

    if (action === 'queue_request_track') {
      const trackPath = await checkedMusicTrack(input.musicRoot, input.trackPath)
      if (!(await queryBoolean(port, password, 'automix'))) {
        throw new Error('Start the timed AI DJ session before queueing request tracks.')
      }
      await execute(port, password, `automix_add_next "${trackPath}"`)
      return Response.json({ message: 'Added the matched local track to the next position in VirtualDJ Automix.', trackPath })
    }

    await execute(port, password, 'mix_now')
    return Response.json({ message: 'Asked VirtualDJ to mix to the next queued track.' })
  } catch (error) {
    if (error instanceof TrackSelectionError) return Response.json({ error: error.message }, { status: 400 })
    const message = error instanceof DOMException && error.name === 'TimeoutError'
      ? 'VirtualDJ did not respond in time. Check that it is open and Network Control is running.'
      : error instanceof Error && /fetch failed|ECONNREFUSED|ENOTFOUND/i.test(error.message)
        ? `Could not reach VirtualDJ on 127.0.0.1:${input.port}. Open VirtualDJ and enable the Network Control extension.`
        : error instanceof Error
          ? error.message
          : 'Aura could not control VirtualDJ.'
    return Response.json({ error: message }, { status: 502 })
  }
}
