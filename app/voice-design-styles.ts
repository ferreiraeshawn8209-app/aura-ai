export const AUSTRIAN_VOICE_DESIGN_STYLES = {
  cinematic: {
    label: 'Cinematic deep',
    voiceName: 'Aura Austrian Male · Cinematic Deep',
    description: 'An original masculine adult voice speaking clear English with a strong, unmistakable Austrian German influence. Deep low baritone, rich chest resonance, mature and lightly gravelly. Add a subtle, controlled metallic sheen to the resonance for a faint futuristic, robotic tint, while keeping the voice warm, natural and recognizably human. Confident, composed and authoritative, with dry intelligent humour and a friendly edge. Deliberate but natural conversational rhythm; crisp, easy-to-understand words. Do not use a synthetic cadence, slow the speech excessively, distort the voice, or imitate any real person or actor.',
  },
  warm: {
    label: 'Warm conversational',
    voiceName: 'Aura Austrian Male · Warm Conversational',
    description: 'An original masculine adult voice speaking clear English with a strong Austrian German influence. Low warm baritone with rounded resonance and a subtle raspy texture. Add a restrained metallic sheen to the resonance for a faint futuristic, robotic tint, while keeping the voice expressive, warm and human. Intelligent, relaxed and personable, with dry humour, confident presence and a friendly edge. Speak naturally at an easy conversational pace, clearly and without exaggerated accent or artificial slowing. Do not use a mechanical cadence or imitate any real person or actor.',
  },
  raspy: {
    label: 'Raspy gravelly',
    voiceName: 'Aura Austrian Male · Raspy Gravelly',
    description: 'An original masculine adult voice speaking clear English with a strong Austrian German influence. Deep baritone, mature, resonant and distinctly gravelly, with a controlled rasp rather than distortion. Add a subtle metallic edge to the resonance for a faint futuristic, robotic tint, but keep the voice natural, expressive and intelligible. Self-assured and commanding while still friendly, with occasional dry humour. Keep the delivery conversational and not excessively slow. Do not use a mechanical cadence or imitate any real person or actor.',
  },
} as const

export const AURA_VOICE_DESIGN_PREVIEW_TEXT = "All systems operational. Ready for your command. Initiating diagnostics; I'll report what I find. I was built for this. Tell me what you need, and we'll sort it out."
export const AURA_VOICE_PREVIEW_TEXT = 'All systems operational. Ready for your command. I was built for this.'

export type AustrianVoiceDesignStyle = keyof typeof AUSTRIAN_VOICE_DESIGN_STYLES

export function isAustrianVoiceDesignStyle(value: unknown): value is AustrianVoiceDesignStyle {
  return typeof value === 'string' && Object.hasOwn(AUSTRIAN_VOICE_DESIGN_STYLES, value)
}
