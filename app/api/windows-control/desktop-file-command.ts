export type UserFileScope = 'all' | 'desktop' | 'documents' | 'downloads' | 'music' | 'pictures' | 'videos'

export type DesktopFileCommand =
  | { action: 'search_files'; folder: UserFileScope; query: string }
  | { action: 'open_file'; folder: UserFileScope; relativePath: string }

const folderPhrase = '(?:desktop|documents?|docs|downloads?|music|pictures?|photos?|videos?)'

function normalizeFolder(value: string): UserFileScope {
  const folder = value.toLowerCase().replace(/\s+folder$/, '').replace(/s$/, '')
  if (folder === 'doc' || folder === 'document') return 'documents'
  if (folder === 'download') return 'downloads'
  if (folder === 'picture' || folder === 'photo') return 'pictures'
  if (folder === 'video') return 'videos'
  if (folder === 'desktop' || folder === 'music') return folder
  return folder as UserFileScope
}

export function desktopFileCommand(text: string): DesktopFileCommand | null {
  const request = text.trim().replace(/[.!?]+$/, '')
  const openFile = new RegExp(
    `^(?:please\\s+)?open\\s+(?:the\\s+)?(?:file\\s+)?(.+?)\\s+(?:in|from)\\s+(?:my\\s+)?(?:the\\s+)?(${folderPhrase})(?:\\s+folder)?$`,
    'i',
  ).exec(request)
  if (openFile?.[1]?.trim() && openFile[2]) {
    return { action: 'open_file', folder: normalizeFolder(openFile[2]), relativePath: openFile[1].trim() }
  }

  const scopedSearch = new RegExp(
    `^(?:please\\s+)?(?:find|search for|look for)\\s+(?:a\\s+)?(?:file\\s+)?(.+?)\\s+(?:in|under|inside)\\s+(?:my\\s+)?(?:the\\s+)?(${folderPhrase})(?:\\s+folder)?$`,
    'i',
  ).exec(request)
  if (scopedSearch?.[1]?.trim() && scopedSearch[2]) {
    return { action: 'search_files', folder: normalizeFolder(scopedSearch[2]), query: scopedSearch[1].trim() }
  }

  const allFilesSearch = /^(?:please\s+)?(?:find|search for|look for)\s+(?:a\s+)?file\s+(.+?)(?:\s+(?:on|in)\s+(?:my\s+)?(?:pc|computer|files?))?$/i.exec(request)
  if (allFilesSearch?.[1]?.trim()) {
    return { action: 'search_files', folder: 'all', query: allFilesSearch[1].trim() }
  }

  const myFilesSearch = /^(?:please\s+)?search\s+(?:my\s+)?files\s+for\s+(.+?)$/i.exec(request)
  if (myFilesSearch?.[1]?.trim()) {
    return { action: 'search_files', folder: 'all', query: myFilesSearch[1].trim() }
  }
  return null
}
