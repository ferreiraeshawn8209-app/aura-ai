export type DesktopTextEntry = {
  windowTitle: string
  fieldName: string
  text: string
}

export type DesktopTextEntryValidation =
  | { ok: true; value: DesktopTextEntry }
  | { ok: false; error: string }

export function validateDesktopTextEntry(value: unknown): DesktopTextEntryValidation {
  if (!value || typeof value !== 'object' || Array.isArray(value)) {
    return { ok: false, error: 'Provide a window, a named text field, and the exact text to enter.' }
  }

  const input = value as { windowTitle?: unknown; fieldName?: unknown; text?: unknown }
  const windowTitle = typeof input.windowTitle === 'string' ? input.windowTitle.trim() : ''
  const fieldName = typeof input.fieldName === 'string' ? input.fieldName.trim() : ''
  const text = typeof input.text === 'string' ? input.text : ''

  if (!windowTitle || windowTitle.length > 160 || /[\u0000-\u001f]/.test(windowTitle)) {
    return { ok: false, error: 'Provide an open window title under 160 characters.' }
  }
  if (!fieldName || fieldName.length > 120 || /[\u0000-\u001f]/.test(fieldName)) {
    return { ok: false, error: 'Provide the exact name of one text field under 120 characters.' }
  }
  if (!text.length || text.length > 4_000 || /[\u0000-\u0008\u000b\u000c\u000e-\u001f\u007f]/.test(text)) {
    return { ok: false, error: 'Text must contain 1–4,000 characters. Only ordinary line breaks and tabs are allowed.' }
  }

  return { ok: true, value: { windowTitle, fieldName, text } }
}
