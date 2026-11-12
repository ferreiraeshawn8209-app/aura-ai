export type DesktopControlTarget = {
  windowTitle: string
  controlName: string
  controlType?: string
}

export type ConversationMessage = { role: string; content: string }

const SENSITIVE_CONTROL = /\b(?:delete|remove|send|submit|publish|post|purchase|buy|pay|transfer|share|invite|revoke|erase|format|factory\s+reset|reset|sign\s+in|log\s+in|login|checkout|place\s+order|confirm\s+payment)\b/i
const AFFIRMATIVE_CONFIRMATION = /^(?:yes|yes[,.!\s]+(?:please|do it|proceed|go ahead)?|confirm(?:ed)?|do it|go ahead|proceed|that(?:'s| is) correct)[.!\s]*$/i

export function isSensitiveDesktopControl(controlName: string): boolean {
  return SENSITIVE_CONTROL.test(controlName)
}

export function validateDesktopControlTarget(value: unknown): { ok: true; value: DesktopControlTarget } | { ok: false; error: string } {
  if (!value || typeof value !== 'object' || Array.isArray(value)) {
    return { ok: false, error: 'Choose one visible control in one open window.' }
  }
  const candidate = value as Record<string, unknown>
  const windowTitle = typeof candidate.windowTitle === 'string' ? candidate.windowTitle.trim() : ''
  const controlName = typeof candidate.controlName === 'string' ? candidate.controlName.trim() : ''
  const controlType = typeof candidate.controlType === 'string' ? candidate.controlType.trim() : undefined
  if (!windowTitle || windowTitle.length > 160 || /[\u0000-\u001f]/.test(windowTitle)) {
    return { ok: false, error: 'Provide one open window title under 160 characters.' }
  }
  if (!controlName || controlName.length > 160 || /[\u0000-\u001f]/.test(controlName)) {
    return { ok: false, error: 'Provide the exact accessible control name under 160 characters.' }
  }
  if (controlType && !['Button', 'MenuItem', 'Hyperlink', 'TabItem', 'ListItem', 'CheckBox', 'RadioButton'].includes(controlType)) {
    return { ok: false, error: 'That control type cannot be activated by Aura.' }
  }
  return { ok: true, value: { windowTitle, controlName, ...(controlType ? { controlType } : {}) } }
}

/** Require a separate, unambiguous affirmative reply to Aura's matching confirmation prompt. */
export function hasConfirmedSensitiveDesktopControl(
  history: ConversationMessage[],
  target: DesktopControlTarget,
): boolean {
  if (!isSensitiveDesktopControl(target.controlName)) return true
  const lastUserIndex = history.findLastIndex((message) => message.role === 'user')
  if (lastUserIndex < 1 || lastUserIndex !== history.length - 1) return false
  const userReply = history[lastUserIndex].content.trim()
  const confirmationPrompt = history[lastUserIndex - 1]
  if (confirmationPrompt.role !== 'assistant' || !AFFIRMATIVE_CONFIRMATION.test(userReply)) return false

  const prompt = confirmationPrompt.content.toLocaleLowerCase()
  return prompt.includes('please confirm') &&
    prompt.includes(target.windowTitle.toLocaleLowerCase()) &&
    prompt.includes(target.controlName.toLocaleLowerCase())
}

export function isDesktopControlConfirmationReply(
  history: ConversationMessage[],
  reply: string,
): boolean {
  const previousAssistant = [...history].reverse().find((message) => message.role === 'assistant')
  return Boolean(
    previousAssistant?.content.toLocaleLowerCase().includes('please confirm: activate') &&
    AFFIRMATIVE_CONFIRMATION.test(reply.trim()),
  )
}
