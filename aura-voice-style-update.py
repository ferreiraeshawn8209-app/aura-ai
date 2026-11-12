from pathlib import Path
root=Path(r"C:\Users\shawn\Desktop\T1000-main\aura-ai-integration")
changes={}
def read(p):
    if p not in changes: changes[p]=(root/p).read_text(encoding="utf-8-sig")
    return changes[p]
def replace(p, old, new, count=None):
    s=read(p)
    n=s.count(old)
    if n==0 or (count is not None and n!=count): raise RuntimeError(f"Unexpected source for {p}: {n} matches")
    changes[p]=s.replace(old,new)
models="lib/aura-voice/src/main/kotlin/com/aura/voice/VoiceModels.kt"
replace(models,"    val pitch: Float = 1.0f,\n) {","    val pitch: Float = 1.0f,\n    val styleExaggeration: Float = 0.15f,\n) {",1)
replace(models,"        pitch = pitch.coerceIn(0.1f, 4.0f),","        pitch = pitch.coerceIn(0.1f, 4.0f),\n        styleExaggeration = if (styleExaggeration.isFinite()) styleExaggeration.coerceIn(0.0f, 1.0f) else 0.15f,",1)
prefs="lib/aura-voice/src/main/kotlin/com/aura/voice/android/SharedPreferencesVoiceSettingsStore.kt"
replace(prefs,"        pitch = preferences.getFloat(KEY_PITCH, 1.0f),","        pitch = preferences.getFloat(KEY_PITCH, 1.0f),\n        styleExaggeration = preferences.getFloat(KEY_STYLE, 0.15f),",1)
replace(prefs,"            .putFloat(KEY_PITCH, settings.pitch)","            .putFloat(KEY_PITCH, settings.pitch)\n            .putFloat(KEY_STYLE, settings.normalized().styleExaggeration)",1)
replace(prefs,'        const val KEY_PITCH = "pitch"','        const val KEY_PITCH = "pitch"\n        const val KEY_STYLE = "style_exaggeration"',1)
transport="app/src/main/java/com/aura/ai/voice/tts/ElevenLabsSpeechTransport.kt"
replace(transport,'put("style", 0.15)','put("style", request.settings.normalized().styleExaggeration)',1)
vm="app/src/main/java/com/aura/ai/ui/settings/SettingsViewModel.kt"
replace(vm,"    val pitch: Float = 1.0f,","    val pitch: Float = 1.0f,\n    val styleExaggeration: Float = 0.15f,",1)
replace(vm,"            pitch = voice.voiceSettings().pitch,","            pitch = voice.voiceSettings().pitch,\n            styleExaggeration = voice.voiceSettings().styleExaggeration,",1)
replace(vm,"                    pitch = current.pitch,","                    pitch = current.pitch,\n                    styleExaggeration = current.styleExaggeration,",1)
replace(vm,"                        pitch = selected.pitch,","                        pitch = selected.pitch,\n                        styleExaggeration = selected.styleExaggeration,",1)
replace(vm,"    fun saveVoiceTuning() {",'''    fun onVoiceStyleChange(value: Float) = _voiceSelection.update { it.copy(styleExaggeration = value) }

    fun saveVoiceStyle() {
        val tuned = voice.voiceSettings().copy(
            styleExaggeration = _voiceSelection.value.styleExaggeration,
        ).normalized()
        val result = voice.updateVoiceSettings(tuned)
        _voiceSelection.update {
            it.copy(
                styleExaggeration = if (result.accepted) tuned.styleExaggeration else voice.voiceSettings().styleExaggeration,
                message = if (result.accepted) "Style exaggeration saved. Preview to hear the change." else
                    result.error?.message ?: "Could not save style exaggeration.",
            )
        }
    }

    fun saveVoiceTuning() {''',1)
replace(vm,'"All systems operational. Ready for your command."','"Roger that. I\'ll be back with an answer. Hasta la vista, baby."',1)
screen="app/src/main/java/com/aura/ai/ui/settings/SettingsScreen.kt"
replace(screen,'''                    } else {
                        Text(
                            "This cloud voice controls its own pitch and speaking style. Aura keeps the selected voice ID and will not switch voices if it becomes unavailable.",''','''                    } else if (voiceSelection.selectedVoiceId?.startsWith("elevenlabs:") == true) {
                        LabeledFloatSlider(
                            label = "Style exaggeration",
                            value = voiceSelection.styleExaggeration,
                            valueLabel = "%.0f%%".format(java.util.Locale.US, voiceSelection.styleExaggeration * 100),
                            range = 0.0f..1.0f,
                            steps = 19,
                            onChange = viewModel::onVoiceStyleChange,
                            onFinished = viewModel::saveVoiceStyle,
                        )
                        Text(
                            "Emphasizes your selected voice's delivery. It does not isolate or guarantee an Austrian accent. Preview after adjusting.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Text(
                            "This cloud voice controls its own pitch and speaking style. Aura keeps the selected voice ID and will not switch voices if it becomes unavailable.",''',1)
orch="app/src/main/java/com/aura/ai/agent/AgentOrchestrator.kt"
replace(orch,'AgentEvent.Acknowledgement("I\'ll be back", spoken)','AgentEvent.Acknowledgement("I\'ll be back with an answer", spoken)',1)
replace(orch,'Keep wording consistent and avoid repeated military catchphrases. ','Use short, disciplined, robotic command-style sentences. An occasional Roger that is acceptable when it adds meaning. When the user clearly ends the conversation, you may use Hasta la vista, baby as an occasional sign-off, never on every reply. ',1)
prompts="app/src/main/java/com/aura/ai/agent/AgentPrompts.kt"
replace(prompts,'You are concise, calm, precise, authoritative, and honest. ','You are concise, calm, precise, authoritative, and honest. Use short, disciplined, robotic command-style sentences. Use Roger that sparingly. When the user clearly ends the conversation, an occasional Hasta la vista, baby sign-off is allowed. ',1)
replace(prompts,'repeat catchphrases, or claim completion','repeat catchphrases on every reply, or claim completion',1)
sanitizer="app/src/main/java/com/aura/ai/agent/ResponseAcknowledgementSanitizer.kt"
replace(sanitizer,r"i['’]?ll\\s+be\\s+back",r"i['’]?ll\\s+be\\s+back(?:\\s+with\\s+an\\s+answer)?",1)
test="app/src/test/java/com/aura/ai/voice/tts/ElevenLabsSpeechTransportTest.kt"
replace(test,'                        voiceId = "elevenlabs:voice-3",','                        voiceId = "elevenlabs:voice-3",\n                        styleExaggeration = 0.7f,',1)
replace(test,'            assertEquals("eleven_multilingual_v2", body.getValue("model_id").jsonPrimitive.contentOrNull)','            assertEquals("eleven_multilingual_v2", body.getValue("model_id").jsonPrimitive.contentOrNull)\n            assertEquals(0.7f, body.getValue("voice_settings").jsonObject.getValue("style").jsonPrimitive.content.toFloat(), 0.0001f)',1)
test2="app/src/test/java/com/aura/ai/ResponseAcknowledgementSanitizerTest.kt"
replace(test2,'    @Test\n    fun preservesOrdinaryAnswers()',"""    @Test
    fun removesFullNewAcknowledgementWithoutLeavingSentenceFragments() {
        assertEquals("The app is open.", ResponseAcknowledgementSanitizer.removeLeadingAcknowledgement("I'll be back with an answer. The app is open."))
        assertEquals("", ResponseAcknowledgementSanitizer.removeLeadingAcknowledgement("I'll be back with an answer."))
    }

    @Test
    fun preservesOrdinaryAnswers()""",1)
changes["lib/aura-voice/src/test/kotlin/com/aura/voice/VoiceStyleSettingsTest.kt"]='''package com.aura.voice

import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceStyleSettingsTest {
    @Test
    fun clampsProviderStyleRangeAndRecoversInvalidValues() {
        assertEquals(0.0f, VoiceSettings(styleExaggeration = -1.0f).normalized().styleExaggeration, 0.0f)
        assertEquals(1.0f, VoiceSettings(styleExaggeration = 2.0f).normalized().styleExaggeration, 0.0f)
        assertEquals(0.15f, VoiceSettings(styleExaggeration = Float.NaN).normalized().styleExaggeration, 0.0f)
        assertEquals(0.15f, VoiceSettings(styleExaggeration = Float.POSITIVE_INFINITY).normalized().styleExaggeration, 0.0f)
    }

    @Test
    fun preservesVoiceIdentityAndSelectedStyle() {
        val settings = VoiceSettings(provider = VoiceProviderType.CLOUD, providerId = "elevenlabs", voiceId = "elevenlabs:chosen", styleExaggeration = 0.7f).normalized()
        assertEquals("elevenlabs:chosen", settings.voiceId)
        assertEquals(0.7f, settings.styleExaggeration, 0.0f)
        assertEquals(0.15f, VoiceSettings().styleExaggeration, 0.0f)
    }
}
'''
for p,s in changes.items():
    (root/p).write_text(s,encoding="utf-8",newline="\n")
print("Updated",len(changes),"source/test files. No app data or credentials changed.")
