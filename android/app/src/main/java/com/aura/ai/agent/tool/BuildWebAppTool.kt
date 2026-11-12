package com.aura.ai.agent.tool

import com.aura.ai.builder.AppBuilderRepository
import javax.inject.Inject

class BuildWebAppTool @Inject constructor(
    private val builder: AppBuilderRepository,
) : Tool {
    override val name = "build_web_app"
    override val description = "Generate a self-contained mobile-friendly HTML app from a description. Saves it privately in T1000 for preview and export; does not publish it or access external services."
    override val parameters = mapOf("request" to "Describe the app and its screens or behavior")

    override suspend fun execute(args: Map<String, String>): ToolResult {
        val request = args["request"].orEmpty().trim()
        if (request.isBlank()) return ToolResult(false, "", "Describe the app you want built.")
        return builder.generate(request).fold(
            onSuccess = { app ->
                ToolResult(true, "Built ${app.fileName}. Open the Build tab in T1000 to preview it and export the HTML.")
            },
            onFailure = { error -> ToolResult(false, "", error.message ?: "Could not generate that app.") },
        )
    }
}
