import { execFile as execFileCallback } from 'node:child_process'
import { lstat, opendir, realpath } from 'node:fs/promises'
import os from 'node:os'
import path from 'node:path'
import { promisify } from 'node:util'

const execFile = promisify(execFileCallback)

export type UserFileScope = 'all' | 'desktop' | 'documents' | 'downloads' | 'music' | 'pictures' | 'videos'
export type UserFileMatch = { folder: Exclude<UserFileScope, 'all'>; name: string; relativePath: string }

const FOLDER_NAMES: Record<Exclude<UserFileScope, 'all'>, string> = {
  desktop: 'Desktop',
  documents: 'Documents',
  downloads: 'Downloads',
  music: 'Music',
  pictures: 'Pictures',
  videos: 'Videos',
}
const MAX_SEARCH_ENTRIES = 4_000
const MAX_SEARCH_RESULTS = 25
const MAX_SEARCH_DEPTH = 5

export function normalizeUserFileScope(value: unknown): UserFileScope | null {
  if (typeof value !== 'string') return null
  const normalized = value.trim().toLowerCase()
  return normalized === 'all' || normalized in FOLDER_NAMES ? normalized as UserFileScope : null
}

export function isPathWithinRoot(root: string, target: string): boolean {
  const relative = path.relative(root, target)
  return relative !== '' && relative !== '..' &&
    !relative.startsWith(`..${path.sep}`) && !path.isAbsolute(relative)
}

export function resolveUserRelativePath(
  profileRoot: string,
  folder: Exclude<UserFileScope, 'all'>,
  relativePath: string,
): { root: string; target: string; relativePath: string } {
  const trimmed = relativePath.trim()
  if (!trimmed || trimmed.length > 500 || /[\u0000-\u001f]/.test(trimmed)) {
    throw new Error('Provide a file path under 500 characters.')
  }
  if (path.isAbsolute(trimmed) || path.win32.isAbsolute(trimmed) || /^[a-z]:/i.test(trimmed)) {
    throw new Error('Use a path relative to the selected user folder.')
  }
  const root = path.resolve(profileRoot, FOLDER_NAMES[folder])
  const target = path.resolve(root, trimmed)
  const normalizedRelativePath = path.relative(root, target)
  if (!isPathWithinRoot(root, target)) throw new Error('That file is outside the selected user folder.')
  return { root, target, relativePath: normalizedRelativePath }
}

function selectedScopes(scope: UserFileScope): Array<Exclude<UserFileScope, 'all'>> {
  return scope === 'all' ? Object.keys(FOLDER_NAMES) as Array<Exclude<UserFileScope, 'all'>> : [scope]
}

export async function searchUserFiles(
  scope: UserFileScope,
  query: string,
  profileRoot = os.homedir(),
): Promise<{ files: UserFileMatch[]; truncated: boolean; foldersChecked: string[] }> {
  const normalizedQuery = query.trim().toLocaleLowerCase()
  if (!normalizedQuery || query.length > 120 || /[\u0000-\u001f]/.test(query)) {
    throw new Error('Enter a file name or search phrase under 120 characters.')
  }

  const home = await realpath(profileRoot)
  const files: UserFileMatch[] = []
  const foldersChecked: string[] = []
  let entriesVisited = 0
  let truncated = false

  for (const folder of selectedScopes(scope)) {
    const requestedRoot = path.resolve(profileRoot, FOLDER_NAMES[folder])
    let root: string
    try {
      root = await realpath(requestedRoot)
      if ((await lstat(requestedRoot)).isSymbolicLink()) continue
    } catch {
      continue
    }
    if (!isPathWithinRoot(home, root)) continue
    foldersChecked.push(folder)
    const pending: Array<{ absolutePath: string; relativePath: string; depth: number }> = [
      { absolutePath: root, relativePath: '', depth: 0 },
    ]

    while (pending.length > 0) {
      const current = pending.pop()!
      let directory
      try {
        directory = await opendir(current.absolutePath)
      } catch {
        continue
      }
      for await (const entry of directory) {
        entriesVisited += 1
        if (entriesVisited > MAX_SEARCH_ENTRIES) {
          truncated = true
          break
        }
        if (entry.name.startsWith('.') || entry.isSymbolicLink()) continue
        const childRelativePath = current.relativePath
          ? path.join(current.relativePath, entry.name)
          : entry.name
        const absolutePath = path.join(current.absolutePath, entry.name)
        if (entry.isDirectory()) {
          if (current.depth < MAX_SEARCH_DEPTH) {
            try {
              const resolvedDirectory = await realpath(absolutePath)
              if (isPathWithinRoot(root, resolvedDirectory)) {
                pending.push({ absolutePath, relativePath: childRelativePath, depth: current.depth + 1 })
              }
            } catch {
              // A directory can disappear or become inaccessible while scanning.
            }
          }
          continue
        }
        if (!entry.isFile()) continue
        if (normalizedQuery && !childRelativePath.toLocaleLowerCase().includes(normalizedQuery)) continue
        files.push({ folder, name: entry.name, relativePath: childRelativePath })
        if (files.length >= MAX_SEARCH_RESULTS) {
          truncated = true
          break
        }
      }
      if (truncated) break
    }
    if (truncated) break
  }

  return { files, truncated, foldersChecked }
}

export async function openUserFile(
  profileRoot: string,
  folder: Exclude<UserFileScope, 'all'>,
  relativePath: string,
): Promise<string> {
  const { root: requestedRoot, target, relativePath: safeRelativePath } =
    resolveUserRelativePath(profileRoot, folder, relativePath)
  const root = await realpath(requestedRoot)
  const rootStats = await lstat(requestedRoot)
  const fileStats = await lstat(target)
  if (rootStats.isSymbolicLink() || fileStats.isSymbolicLink() || !fileStats.isFile()) {
    throw new Error('Aura can only open regular files inside the selected user folder.')
  }
  const resolvedTarget = await realpath(target)
  if (!isPathWithinRoot(root, resolvedTarget)) throw new Error('That file resolves outside the selected user folder.')
  const supportedExtensions = new Set([
    '.txt', '.pdf', '.rtf', '.csv', '.doc', '.docx', '.xls', '.xlsx', '.ppt', '.pptx',
    '.jpg', '.jpeg', '.png', '.gif', '.webp', '.bmp', '.mp3', '.wav', '.m4a', '.flac',
    '.mp4', '.mov', '.avi', '.zip',
  ])
  if (!supportedExtensions.has(path.extname(resolvedTarget).toLowerCase())) {
    throw new Error('Aura can open common documents, images, audio, video, and ZIP files. This file type is not enabled.')
  }
  const escapedPath = resolvedTarget.replace(/'/g, "''")
  await execFile('powershell.exe', [
    '-NoLogo',
    '-NoProfile',
    '-NonInteractive',
    '-Command',
    `$ErrorActionPreference = 'Stop'; Start-Process -FilePath '${escapedPath}' -Verb Open`,
  ], { windowsHide: true, timeout: 15_000, maxBuffer: 16 * 1024, encoding: 'utf8' })
  return safeRelativePath
}
