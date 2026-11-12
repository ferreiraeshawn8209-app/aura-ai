export type DesktopTypeCommand = {
  action: 'type_into_field'
  text: string
  fieldName: string
  windowTitle: string
}

/** Parse a deliberately explicit, quoted command so the text is preserved verbatim. */
export function parseDesktopTypeCommand(request: string): DesktopTypeCommand | null {
  const match = /^(?:please\s+)?type\s+["“]([\s\S]{1,4000}?)["”]\s+into\s+(?:the\s+)?["“]([^"”]{1,120})["”]\s+(?:field|text\s+box)\s+in\s+(?:the\s+)?["“]([^"”]{1,160})["”](?:\s+window)?$/i.exec(request.trim())
  if (!match) return null
  const [, text, fieldName, windowTitle] = match
  if (!text || /[\u0000-\u0008\u000b\u000c\u000e-\u001f\u007f]/.test(text)) return null
  return { action: 'type_into_field', text, fieldName: fieldName.trim(), windowTitle: windowTitle.trim() }
}
