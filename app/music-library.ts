export type MusicFileHandle = {
  readonly kind: 'file'
  readonly name: string
  getFile: () => Promise<File>
}

export type MusicDirectoryHandle = {
  readonly kind: 'directory'
  readonly name: string
  entries: () => AsyncIterableIterator<[string, MusicEntryHandle]>
  getDirectoryHandle: (name: string, options?: { create?: boolean }) => Promise<MusicDirectoryHandle>
  getFileHandle: (name: string, options?: { create?: boolean }) => Promise<MusicWritableFileHandle>
  removeEntry: (name: string) => Promise<void>
  queryPermission?: (descriptor?: { mode?: 'read' | 'readwrite' }) => Promise<PermissionState>
  requestPermission?: (descriptor?: { mode?: 'read' | 'readwrite' }) => Promise<PermissionState>
}

export type MusicWritableFileHandle = MusicFileHandle & {
  createWritable: () => Promise<{ write: (data: File) => Promise<void>; close: () => Promise<void>; abort?: () => Promise<void> }>
}

export type MusicEntryHandle = MusicFileHandle | MusicDirectoryHandle

export type ScannedMusicFile = {
  id: string
  name: string
  relativePath: string
  size: number
  hash: string
  handle: MusicFileHandle
  parent: MusicDirectoryHandle
}

export type MusicDuplicateGroup = {
  id: string
  size: number
  keeper: ScannedMusicFile
  duplicates: ScannedMusicFile[]
}

export type MusicScanResult = {
  audioCount: number
  groups: MusicDuplicateGroup[]
  skippedLarge: number
}

export type GenreSortCandidate = {
  id: string
  name: string
  relativePath: string
  size: number
  lastModified: number
  genre: string
  genreFolder: string
  handle: MusicFileHandle
  parent: MusicDirectoryHandle
}

export type GenreSortPlan = {
  candidates: GenreSortCandidate[]
  skippedUnsupported: number
  skippedNoGenre: number
  skippedLarge: number
}

export type GenreSortResult = {
  moved: string[]
  copiedButKept: string[]
  skipped: string[]
}

const AUDIO_EXTENSIONS = new Set(['mp3', 'm4a', 'flac', 'wav', 'aac', 'ogg', 'opus', 'wma', 'aiff', 'aif', 'alac', 'mp4'])
const MAX_HASH_BYTES = 256 * 1024 * 1024
const MAX_AUDIO_FILES = 25_000
const MAX_TAG_BYTES = 8 * 1024 * 1024
const ID3_GENRES = [
  'Blues', 'Classic Rock', 'Country', 'Dance', 'Disco', 'Funk', 'Grunge', 'Hip-Hop', 'Jazz', 'Metal', 'New Age', 'Oldies', 'Other', 'Pop', 'R&B', 'Rap',
  'Reggae', 'Rock', 'Techno', 'Industrial', 'Alternative', 'Ska', 'Death Metal', 'Pranks', 'Soundtrack', 'Euro-Techno', 'Ambient', 'Trip-Hop', 'Vocal', 'Jazz+Funk',
  'Fusion', 'Trance', 'Classical', 'Instrumental', 'Acid', 'House', 'Game', 'Sound Clip', 'Gospel', 'Noise', 'Alternative Rock', 'Bass', 'Soul', 'Punk',
  'Space', 'Meditative', 'Instrumental Pop', 'Instrumental Rock', 'Ethnic', 'Gothic', 'Darkwave', 'Techno-Industrial', 'Electronic', 'Pop-Folk', 'Eurodance', 'Dream',
  'Southern Rock', 'Comedy', 'Cult', 'Gangsta', 'Top 40', 'Christian Rap', 'Pop/Funk', 'Jungle', 'Native American', 'Cabaret', 'New Wave', 'Psychedelic', 'Rave', 'Showtunes',
  'Trailer', 'Lo-Fi', 'Tribal', 'Acid Punk', 'Acid Jazz', 'Polka', 'Retro', 'Musical', 'Rock & Roll', 'Hard Rock', 'Folk', 'Folk-Rock', 'National Folk', 'Swing',
  'Fast Fusion', 'Bebop', 'Latin', 'Revival', 'Celtic', 'Bluegrass', 'Avantgarde', 'Gothic Rock', 'Progressive Rock', 'Psychedelic Rock', 'Symphonic Rock', 'Slow Rock', 'Big Band', 'Chorus',
  'Easy Listening', 'Acoustic', 'Humour', 'Speech', 'Chanson', 'Opera', 'Chamber Music', 'Sonata', 'Symphony', 'Booty Bass', 'Primus', 'Porn Groove', 'Satire', 'Slow Jam',
  'Club', 'Tango', 'Samba', 'Folklore', 'Ballad', 'Power Ballad', 'Rhythmic Soul', 'Freestyle', 'Duet', 'Punk Rock', 'Drum Solo', 'A Cappella', 'Euro-House', 'Dance Hall',
  'Goa', 'Drum & Bass', 'Club-House', 'Hardcore', 'Terror', 'Indie', 'BritPop', 'Negerpunk', 'Polsk Punk', 'Beat', 'Christian Gangsta Rap', 'Heavy Metal', 'Black Metal', 'Crossover',
  'Contemporary Christian', 'Christian Rock', 'Merengue', 'Salsa', 'Thrash Metal', 'Anime', 'JPop', 'Synthpop',
]

function isAudioFile(name: string) {
  const extension = name.split('.').at(-1)?.toLowerCase()
  return extension ? AUDIO_EXTENSIONS.has(extension) : false
}

async function sha256(file: File) {
  if (!globalThis.crypto?.subtle) throw new Error('This browser does not provide secure file hashing. Open Aura on localhost or through HTTPS.')
  const digest = await globalThis.crypto.subtle.digest('SHA-256', await file.arrayBuffer())
  return Array.from(new Uint8Array(digest), (byte) => byte.toString(16).padStart(2, '0')).join('')
}

function genreFromTagValue(rawValue: string) {
  const value = rawValue.replace(/\0/g, '').trim()
  if (!value) return null
  const numeric = /^\(?([0-9]{1,3})\)?$/.exec(value)
  const id3Numeric = /^\(([0-9]{1,3})\)/.exec(value)
  const code = Number(numeric?.[1] ?? id3Numeric?.[1])
  if ((numeric || id3Numeric) && Number.isInteger(code)) return ID3_GENRES[code] ?? `Genre ${code}`
  const cleaned = value.replace(/^\([0-9]{1,3}\)/, '').trim()
  return cleaned || null
}

function decodeId3Text(data: Uint8Array) {
  if (data.length < 2) return ''
  const encoding = data[0]
  const payload = data.subarray(1)
  try {
    if (encoding === 1) return new TextDecoder('utf-16').decode(payload)
    if (encoding === 2) return new TextDecoder('utf-16be').decode(payload)
    if (encoding === 3) return new TextDecoder('utf-8').decode(payload)
    return new TextDecoder('windows-1252').decode(payload)
  } catch {
    return ''
  }
}

async function readMp3Genre(file: File) {
  const head = new Uint8Array(await file.slice(0, MAX_TAG_BYTES).arrayBuffer())
  if (head.length >= 10 && String.fromCharCode(...head.subarray(0, 3)) === 'ID3') {
    const version = head[3]
    const tagBytes = (head[6] << 21) | (head[7] << 14) | (head[8] << 7) | head[9]
    const tagEnd = Math.min(head.length, 10 + tagBytes)
    let offset = 10
    while (offset + 10 <= tagEnd && head[offset] !== 0) {
      const frameId = String.fromCharCode(...head.subarray(offset, offset + 4))
      if (!/^[A-Z0-9]{4}$/.test(frameId)) break
      const size = version >= 4
        ? (head[offset + 4] << 21) | (head[offset + 5] << 14) | (head[offset + 6] << 7) | head[offset + 7]
        : (head[offset + 4] * 0x1000000) + (head[offset + 5] << 16) + (head[offset + 6] << 8) + head[offset + 7]
      if (size <= 0 || offset + 10 + size > tagEnd) break
      if (frameId === 'TCON') {
        const genre = genreFromTagValue(decodeId3Text(head.subarray(offset + 10, offset + 10 + size)))
        if (genre) return genre
      }
      offset += 10 + size
    }
  }

  if (file.size >= 128) {
    const tail = new Uint8Array(await file.slice(file.size - 128).arrayBuffer())
    if (String.fromCharCode(...tail.subarray(0, 3)) === 'TAG') {
      const genreCode = tail[127]
      if (genreCode !== 255) return ID3_GENRES[genreCode] ?? `Genre ${genreCode}`
    }
  }
  return null
}

async function readFlacGenre(file: File) {
  const bytes = new Uint8Array(await file.slice(0, MAX_TAG_BYTES).arrayBuffer())
  if (String.fromCharCode(...bytes.subarray(0, 4)) !== 'fLaC') return null
  let offset = 4
  while (offset + 4 <= bytes.length) {
    const header = bytes[offset]
    const blockType = header & 0x7f
    const blockSize = (bytes[offset + 1] << 16) | (bytes[offset + 2] << 8) | bytes[offset + 3]
    const blockEnd = offset + 4 + blockSize
    if (blockEnd > bytes.length) return null
    if (blockType === 4) {
      const block = bytes.subarray(offset + 4, blockEnd)
      if (block.length < 8) return null
      const view = new DataView(block.buffer, block.byteOffset, block.byteLength)
      let cursor = 0
      const vendorLength = view.getUint32(cursor, true)
      cursor += 4 + vendorLength
      if (cursor + 4 > block.length) return null
      const commentCount = view.getUint32(cursor, true)
      cursor += 4
      for (let index = 0; index < commentCount && cursor + 4 <= block.length; index += 1) {
        const length = view.getUint32(cursor, true)
        cursor += 4
        if (length > block.length - cursor) return null
        const comment = new TextDecoder('utf-8').decode(block.subarray(cursor, cursor + length))
        cursor += length
        if (comment.slice(0, 6).toLowerCase() === 'genre=') {
          const genre = genreFromTagValue(comment.slice(6).split('\0')[0])
          if (genre) return genre
        }
      }
      return null
    }
    offset = blockEnd
    if (header & 0x80) break
  }
  return null
}

function genreFolderName(genre: string) {
  const safeGenre = genre
    .replace(/[\\/:*?"<>|\u0000-\u001f]/g, ' ')
    .replace(/\s+/g, ' ')
    .replace(/[. ]+$/g, '')
    .trim()
    .slice(0, 48)
  return `Genre - ${safeGenre || 'Unclassified'}`
}

async function readGenre(file: File) {
  const extension = file.name.split('.').at(-1)?.toLowerCase()
  if (extension === 'mp3') return readMp3Genre(file)
  if (extension === 'flac') return readFlacGenre(file)
  return undefined
}

async function collectAudioFiles(
  directory: MusicDirectoryHandle,
  relativeDirectory: string,
  found: Array<{ handle: MusicFileHandle; parent: MusicDirectoryHandle; relativePath: string }>,
) {
  for await (const [name, entry] of directory.entries()) {
    if (entry.kind === 'directory') {
      if (name.toLowerCase().startsWith('aura-duplicates-review')) continue
      await collectAudioFiles(entry, relativeDirectory ? `${relativeDirectory}/${name}` : name, found)
      continue
    }
    if (!isAudioFile(name)) continue
    found.push({ handle: entry, parent: directory, relativePath: relativeDirectory ? `${relativeDirectory}/${name}` : name })
    if (found.length >= MAX_AUDIO_FILES) throw new Error(`This folder contains more than ${MAX_AUDIO_FILES.toLocaleString()} audio files. Choose a smaller folder to scan.`)
  }
}

export async function scanMusicDirectory(
  root: MusicDirectoryHandle,
  onProgress: (message: string) => void,
): Promise<MusicScanResult> {
  const files: Array<{ handle: MusicFileHandle; parent: MusicDirectoryHandle; relativePath: string }> = []
  onProgress('Listing audio files in the folder and its subfolders…')
  await collectAudioFiles(root, '', files)
  const bySize = new Map<number, typeof files>()
  for (const file of files) {
    const size = (await file.handle.getFile()).size
    const matches = bySize.get(size) ?? []
    matches.push(file)
    bySize.set(size, matches)
  }

  const candidates = Array.from(bySize.values()).filter((bucket) => bucket.length > 1).flat()
  const hashGroups = new Map<string, ScannedMusicFile[]>()
  let skippedLarge = 0
  let checked = 0
  for (const candidate of candidates) {
    const file = await candidate.handle.getFile()
    if (file.size === 0) continue
    if (file.size > MAX_HASH_BYTES) {
      skippedLarge += 1
      continue
    }
    checked += 1
    onProgress(`Checking file contents ${checked} of ${candidates.length}…`)
    const hash = await sha256(file)
    const scanned: ScannedMusicFile = {
      id: candidate.relativePath,
      name: candidate.handle.name,
      relativePath: candidate.relativePath,
      size: file.size,
      hash,
      handle: candidate.handle,
      parent: candidate.parent,
    }
    const matching = hashGroups.get(hash) ?? []
    matching.push(scanned)
    hashGroups.set(hash, matching)
  }

  const groups = Array.from(hashGroups.entries())
    .filter(([, matching]) => matching.length > 1)
    .map(([hash, matching]) => {
      const ordered = matching.sort((left, right) => left.relativePath.localeCompare(right.relativePath))
      return { id: hash, size: ordered[0].size, keeper: ordered[0], duplicates: ordered.slice(1) }
    })
    .sort((left, right) => left.keeper.relativePath.localeCompare(right.keeper.relativePath))

  return { audioCount: files.length, groups, skippedLarge }
}

export async function planGenreSort(
  root: MusicDirectoryHandle,
  onProgress: (message: string) => void,
): Promise<GenreSortPlan> {
  const files: Array<{ handle: MusicFileHandle; parent: MusicDirectoryHandle; relativePath: string }> = []
  onProgress('Reading genre tags from MP3 and FLAC files…')
  await collectAudioFiles(root, '', files)
  const plan: GenreSortPlan = { candidates: [], skippedUnsupported: 0, skippedNoGenre: 0, skippedLarge: 0 }
  let processed = 0
  for (const entry of files) {
    processed += 1
    if (processed === 1 || processed % 50 === 0 || processed === files.length) {
      onProgress(`Reading track tags ${processed} of ${files.length}…`)
    }
    const file = await entry.handle.getFile()
    if (file.size > MAX_HASH_BYTES) {
      plan.skippedLarge += 1
      continue
    }
    const genre = await readGenre(file)
    if (genre === undefined) {
      plan.skippedUnsupported += 1
      continue
    }
    if (!genre) {
      plan.skippedNoGenre += 1
      continue
    }
    plan.candidates.push({
      id: entry.relativePath,
      name: entry.handle.name,
      relativePath: entry.relativePath,
      size: file.size,
      lastModified: file.lastModified,
      genre,
      genreFolder: genreFolderName(genre),
      handle: entry.handle,
      parent: entry.parent,
    })
  }
  return plan
}

function uniqueMusicName(name: string, existing: Set<string>) {
  if (!existing.has(name.toLocaleLowerCase())) return name
  const dot = name.lastIndexOf('.')
  const base = dot > 0 ? name.slice(0, dot) : name
  const extension = dot > 0 ? name.slice(dot) : ''
  let suffix = 2
  while (existing.has(`${base} (${suffix})${extension}`.toLocaleLowerCase())) suffix += 1
  return `${base} (${suffix})${extension}`
}

export async function sortMusicByGenre(
  root: MusicDirectoryHandle,
  candidates: GenreSortCandidate[],
  onProgress: (message: string) => void,
): Promise<GenreSortResult> {
  const permission = await root.queryPermission?.({ mode: 'readwrite' })
  const granted = permission === 'granted' || (await root.requestPermission?.({ mode: 'readwrite' })) === 'granted'
  if (!granted) throw new Error('Aura no longer has write permission for that folder. Choose it again and allow changes in your browser.')

  const result: GenreSortResult = { moved: [], copiedButKept: [], skipped: [] }
  const existingByGenre = new Map<string, Set<string>>()
  for (let index = 0; index < candidates.length; index += 1) {
    const candidate = candidates[index]
    onProgress(`Sorting track ${index + 1} of ${candidates.length}: ${candidate.name}`)
    let destination: MusicDirectoryHandle | null = null
    let targetName = ''
    let targetCreated = false
    try {
      const source = await candidate.handle.getFile()
      if (source.size !== candidate.size || source.lastModified !== candidate.lastModified) {
        result.skipped.push(`${candidate.relativePath} changed after review`)
        continue
      }
      if (candidate.relativePath === `${candidate.genreFolder}/${candidate.name}`) {
        result.skipped.push(`${candidate.relativePath} is already sorted`)
        continue
      }

      destination = await root.getDirectoryHandle(candidate.genreFolder, { create: true })
      let existing = existingByGenre.get(candidate.genreFolder)
      if (!existing) {
        existing = new Set<string>()
        for await (const [name] of destination.entries()) existing.add(name.toLocaleLowerCase())
        existingByGenre.set(candidate.genreFolder, existing)
      }
      targetName = uniqueMusicName(candidate.name, existing)
      const originalHash = await sha256(source)
      const targetHandle = await destination.getFileHandle(targetName, { create: true })
      targetCreated = true
      const writer = await targetHandle.createWritable()
      try {
        await writer.write(source)
        await writer.close()
      } catch (error) {
        await writer.abort?.().catch(() => undefined)
        throw error
      }

      const copied = await targetHandle.getFile()
      if (copied.size !== source.size || await sha256(copied) !== originalHash) {
        await destination.removeEntry(targetName).catch(() => undefined)
        result.skipped.push(`${candidate.relativePath} did not pass the copy check`)
        continue
      }
      const currentSource = await candidate.handle.getFile()
      if (currentSource.size !== source.size || await sha256(currentSource) !== originalHash) {
        await destination.removeEntry(targetName).catch(() => undefined)
        result.skipped.push(`${candidate.relativePath} changed while it was being sorted`)
        continue
      }

      try {
        await candidate.parent.removeEntry(candidate.name)
        existing.add(targetName.toLocaleLowerCase())
        result.moved.push(candidate.id)
      } catch {
        existing.add(targetName.toLocaleLowerCase())
        result.copiedButKept.push(`${candidate.relativePath} (verified copy saved as ${candidate.genreFolder}/${targetName}; original kept)`)
      }
    } catch {
      if (targetCreated && destination && targetName) await destination.removeEntry(targetName).catch(() => undefined)
      result.skipped.push(`${candidate.relativePath} could not be sorted`)
    }
  }
  return result
}

export async function removeSelectedDuplicates(root: MusicDirectoryHandle, files: ScannedMusicFile[]) {
  const permission = await root.queryPermission?.({ mode: 'readwrite' })
  const granted = permission === 'granted' || (await root.requestPermission?.({ mode: 'readwrite' })) === 'granted'
  if (!granted) throw new Error('Aura no longer has write permission for that folder. Scan it again and allow changes in your browser.')

  const removed: string[] = []
  const skipped: string[] = []
  for (const duplicate of files) {
    try {
      const currentFile = await duplicate.handle.getFile()
      if (currentFile.size !== duplicate.size || await sha256(currentFile) !== duplicate.hash) {
        skipped.push(`${duplicate.relativePath} changed after the scan`)
        continue
      }
      await duplicate.parent.removeEntry(duplicate.name)
      removed.push(duplicate.id)
    } catch {
      skipped.push(`${duplicate.relativePath} could not be removed`)
    }
  }
  return { removed, skipped }
}

export function formatMusicFileSize(bytes: number) {
  if (bytes < 1_000_000) return `${(bytes / 1_000).toFixed(0)} KB`
  return `${(bytes / 1_000_000).toFixed(1)} MB`
}
