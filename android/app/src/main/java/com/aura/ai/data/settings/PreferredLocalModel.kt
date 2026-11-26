package com.aura.ai.data.settings

/**
 * The local model Aura prefers on the paired Windows PC.
 *
 * The identity was checked on 2026-11-26 against Hugging Face, not inferred from the family name:
 * TheBloke/WizardLM-7B-uncensored-GGUF ships `WizardLM-7B-uncensored.Q4_K_M.gguf`, quantised from
 * QuixiAI/WizardLM-7B-Uncensored (Eric Hartford's repository; the old ehartford/ path redirects
 * there). The file is 4,081,009,920 bytes and its SHA-256 is recorded here so the desktop installer
 * and any future native path can prove they have the same artefact.
 *
 * The tag is the one the desktop app imports into Ollama. Aura sends exactly this tag; when the PC
 * does not list it, Aura reports that instead of quietly asking another model.
 */
object PreferredLocalModel {
    const val TAG = "wizardlm-uncensored:7b-q4_k_m"
    const val FAMILY = "WizardLM Uncensored"
    const val DISPLAY_NAME = "WizardLM 7B Uncensored (Q4_K_M)"
    const val SOURCE_REPO = "TheBloke/WizardLM-7B-uncensored-GGUF"
    const val SOURCE_FILE = "WizardLM-7B-uncensored.Q4_K_M.gguf"
    const val EXPECTED_BYTES = 4_081_009_920L
    const val SHA256 = "4280add7a95263033bfe6344f67eb96d78a2b265c20bd96f0445e0f5f1dc6baf"

    /** The lightweight Qwen model earlier Aura builds used as their local default. */
    const val LEGACY_DEFAULT_TAG = "qwen3:1.7b"

    fun isPreferred(tag: String?): Boolean = tag?.trim().equals(TAG, ignoreCase = true)

    /**
     * The model to switch to once the PC confirms it is installed, or null to leave the saved
     * choice alone. A user who deliberately saved another model keeps it.
     */
    fun adoptInstalled(savedModel: String?, installedTags: List<String>): String? {
        val installed = installedTags.any { it.equals(TAG, ignoreCase = true) }
        if (!installed) return null
        val saved = savedModel?.trim().orEmpty()
        return when {
            saved.isBlank() -> TAG
            saved.equals(LEGACY_DEFAULT_TAG, ignoreCase = true) -> TAG
            else -> null
        }
    }
}
