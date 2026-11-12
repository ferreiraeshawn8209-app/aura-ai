import { readdir, realpath, stat } from 'node:fs/promises'
import path from 'node:path'

export const runtime = 'nodejs'

const AUDIO_EXTENSIONS = new Set(['mp3', 'm4a', 'flac', 'wav', 'aac', 'ogg', 'opus', 'wma', 'aiff', 'aif', 'alac', 'mp4'])
const MAX_AUDIO_FILES = 25_000
const MAX_DEPTH = 20

type AudioCandidate = { path: string; name: string; titleScore: number; artistScore: number; score: number }

function isLocalPageRequest(request: Request) {
  const url = new URL(request.url)
  const host = request.headers.get('host')
  if (!host) return false
  const hostname = url.hostname.replace(/^\[|\]$/g, '').toLowerCase()
  const local = hostname === 'localhost' || hostname === '127.0.0.1' || hostname === '::1'
  const origin = request.headers.get('origin')
  const fetchSite = request.headers.get('sec-fetch-site')
  return local && (!origin || origin === `${url.protocol}//${host}`) && (!fetchSite || fetchSite === 'same-origin' || fetchSite === 'none')
}

function normalize(value: string) {
  return value
    .normalize('NFKD')
    .replace(/[\u0300-\u036f]/g, '')
    .toLocaleLowerCase()
    .replace(/\.[a-z0-9]{2,5}$/i, '')
    .replace(/[^\p{L}\p{N}]+/gu, ' ')
    .trim()
}

function tokenCoverage(query: string, candidate: string) {
  const tokens = [...new Set(normalize(query).split(/\s+/).filter((token) => token.length > 1))]
  if (!tokens.length) return 0
  const candidateTokens = new Set(normalize(candidate).split(/\s+/))
  return tokens.filter((token) => candidateTokens.has(token)).length / tokens.length
}

async function collectAudio(root: string) {
  const pending: Array<{ directory: string; depth: number }> = [{ directory: root, depth: 0 }]
  const found: string[] = []

  while (pending.length) {
    const current = pending.pop()!
    if (current.depth > MAX_DEPTH) continue
    const entries = await readdir(current.directory, { withFileTypes: true })
    for (const entry of entries) {
      if (entry.isSymbolicLink()) continue
      const fullPath = path.join(current.directory, entry.name)
      if (entry.isDirectory()) {
        if (['$recycle.bin', 'system volume information', 'aura-duplicates-review'].includes(entry.name.toLocaleLowerCase())) continue
        pending.push({ directory: fullPath, depth: current.depth + 1 })
        continue
      }
      if (!entry.isFile()) continue
      if (AUDIO_EXTENSIONS.has(path.extname(entry.name).slice(1).toLocaleLowerCase())) {
        found.push(fullPath)
        if (found.length >= MAX_AUDIO_FILES) return found
      }
    }
  }
  return found
}

export async function POST(request: Request) {
  if (!isLocalPageRequest(request)) return Response.json({ error: 'Local music search is available only in Aura on this PC.' }, { status: 403 })

  let payload: unknown
  try {
    payload = await request.json()
  } catch {
    return Response.json({ error: 'The music search request was not valid JSON.' }, { status: 400 })
  }

  if (!payload || typeof payload !== 'object') return Response.json({ error: 'Enter a music folder and song details.' }, { status: 400 })
  const input = payload as { musicRoot?: unknown; songTitle?: unknown; artist?: unknown }
  if (typeof input.musicRoot !== 'string' || input.musicRoot.trim().length === 0 || input.musicRoot.length > 1024) {
    return Response.json({ error: 'Enter the full path to your Windows music folder.' }, { status: 400 })
  }
  if (typeof input.songTitle !== 'string' || typeof input.artist !== 'string' || !input.songTitle.trim() || !input.artist.trim()) {
    return Response.json({ error: 'Enter both the song title and artist.' }, { status: 400 })
  }
  if (input.songTitle.length > 200 || input.artist.length > 200) return Response.json({ error: 'Song details are too long.' }, { status: 400 })

  try {
    const root = await realpath(input.musicRoot.trim())
    if (!(await stat(root)).isDirectory()) return Response.json({ error: 'The music folder path is not a folder.' }, { status: 400 })
    const paths = await collectAudio(root)
    const candidates: AudioCandidate[] = []

    for (const fullPath of paths) {
      const basename = path.basename(fullPath)
      const titleScore = tokenCoverage(input.songTitle, basename)
      const artistScore = tokenCoverage(input.artist, basename)
      if (titleScore < 0.5 || artistScore < 0.5) continue
      candidates.push({
        path: fullPath,
        name: basename,
        titleScore,
        artistScore,
        score: titleScore * 0.65 + artistScore * 0.35,
      })
    }

    candidates.sort((a, b) => b.score - a.score || a.path.localeCompare(b.path))
    const top = candidates.slice(0, 8)
    const distinctBest = top.length === 1 || top[0].score - top[1].score >= 0.16
    const exactBest = Boolean(top[0] && top[0].titleScore >= 0.99 && top[0].artistScore >= 0.99 && distinctBest)
    return Response.json({
      scanned: paths.length,
      capped: paths.length >= MAX_AUDIO_FILES,
      autoMatch: exactBest,
      matches: top.map(({ path: fullPath, name, titleScore, artistScore, score }) => ({
        path: fullPath,
        name,
        titleScore: Math.round(titleScore * 100),
        artistScore: Math.round(artistScore * 100),
        score: Math.round(score * 100),
      })),
    })
  } catch (error) {
    return Response.json({ error: error instanceof Error ? error.message : 'Aura could not scan that music folder.' }, { status: 400 })
  }
}
