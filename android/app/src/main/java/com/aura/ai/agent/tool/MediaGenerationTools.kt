package com.aura.ai.agent.tool

import com.aura.ai.media.OpenRouterMediaRepository
import javax.inject.Inject

class CreateImageTool @Inject constructor(
    private val media: OpenRouterMediaRepository,
) : Tool {
    override val name = "create_image"
    override val description = "Generate an image from the user's explicit description using the configured OpenRouter API key. Saves it locally and makes it available in More > Creations. The provider may bill the account."
    override val parameters = mapOf(
        "prompt" to "A detailed description of the image to create",
        "model" to "Optional OpenRouter image model ID; defaults to a fast, lower-cost image model",
    )

    override suspend fun execute(args: Map<String, String>): ToolResult {
        val prompt = args["prompt"].orEmpty().trim()
        if (prompt.isBlank()) return ToolResult(false, "", "Describe the image to create.")
        if (prompt.length > 2_000) return ToolResult(false, "", "Keep the image description under 2,000 characters.")
        return media.generateImage(prompt, args["model"].orEmpty().ifBlank { DEFAULT_IMAGE_MODEL }).fold(
            onSuccess = { ToolResult(true, "Image saved as ${it.fileName}. Open More > Creations to view it. OpenRouter usage may be billed.") },
            onFailure = { ToolResult(false, "", it.message ?: "Image generation failed.") },
        )
    }

    private companion object {
        const val DEFAULT_IMAGE_MODEL = "google/gemini-3.1-flash-lite-image"
    }
}

class CreateVideoTool @Inject constructor(
    private val media: OpenRouterMediaRepository,
) : Tool {
    override val name = "create_video"
    override val description = "Generate a short 4-, 6-, or 8-second silent 720p video from a text description using OpenRouter. For image-to-video, the user must provide a public, directly accessible HTTPS image URL; pass it as first_frame_image_url. Video generation can take several minutes and provider charges apply. Saves it locally in More > Creations."
    override val parameters = mapOf(
        "prompt" to "A detailed description of the short video scene",
        "duration_seconds" to "4, 6, or 8 seconds; defaults to 4 seconds",
        "first_frame_image_url" to "Optional public HTTPS URL for the image to animate; must link directly to an image",
        "model" to "Optional OpenRouter video model ID; defaults to Veo 3.1 Lite",
    )

    override suspend fun execute(args: Map<String, String>): ToolResult {
        val prompt = args["prompt"].orEmpty().trim()
        if (prompt.isBlank()) return ToolResult(false, "", "Describe the video to create.")
        if (prompt.length > 2_000) return ToolResult(false, "", "Keep the video description under 2,000 characters.")
        val duration = args["duration_seconds"]?.toIntOrNull() ?: 4
        if (duration !in setOf(4, 6, 8)) return ToolResult(false, "", "Choose a 4-, 6-, or 8-second video.")
        return media.generateVideo(
            prompt = prompt,
            model = args["model"].orEmpty().ifBlank { DEFAULT_VIDEO_MODEL },
            durationSeconds = duration,
            firstFrameImageUrl = args["first_frame_image_url"].orEmpty().ifBlank { null },
        ).fold(
            onSuccess = { ToolResult(true, "Video saved as ${it.fileName}. Open More > Creations to play it. OpenRouter usage may be billed.") },
            onFailure = { ToolResult(false, "", it.message ?: "Video generation failed.") },
        )
    }

    private companion object {
        const val DEFAULT_VIDEO_MODEL = "google/veo-3.1-lite"
    }
}
