/** Match a visible top-level window title to the exact base name of a file. */
export function fileWindowTitleMatches(title: string, fileName: string): boolean {
  const expected = fileName.trim().toLocaleLowerCase()
  if (!expected) return false
  return title
    .split(/\s+[—–-]\s+/)
    .some((part) => part.trim().replace(/^\*/, '').toLocaleLowerCase() === expected)
}
