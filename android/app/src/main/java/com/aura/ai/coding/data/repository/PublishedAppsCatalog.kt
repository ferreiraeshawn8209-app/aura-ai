package com.aura.ai.coding.data.repository

/** Pure HTML helpers for the generated-app gallery published under /apps/. */
internal object PublishedAppsCatalog {
    private val safeFileName = Regex("[A-Za-z0-9][A-Za-z0-9._-]*\\.html", RegexOption.IGNORE_CASE)
    private val catalogEntry = Regex("<a\\b[^>]*data-aura-app=\"([A-Za-z0-9][A-Za-z0-9._-]*\\.html)\"", RegexOption.IGNORE_CASE)

    fun isSafeAppFileName(fileName: String): Boolean =
        safeFileName.matches(fileName) && !fileName.equals("index.html", ignoreCase = true)

    fun existingEntries(html: String?): Set<String> = catalogEntry.findAll(html.orEmpty())
        .map { it.groupValues[1] }
        .filter(::isSafeAppFileName)
        .toSet()

    fun render(repositoryName: String, fileNames: Collection<String>): String {
        val entries = fileNames.filter(::isSafeAppFileName).distinct().sortedDescending()
        val title = escapeHtml(repositoryName)
        val appList = if (entries.isEmpty()) {
            "<p>No generated apps have been added yet.</p>"
        } else {
            entries.joinToString("\n") { fileName ->
                val label = escapeHtml(fileName.removeSuffix(".html").replace('-', ' ').replace('_', ' '))
                "<li><a data-aura-app=\"$fileName\" href=\"$fileName\">$label</a></li>"
            }.let { "<ul>\n$it\n</ul>" }
        }
        return """<!doctype html>
            |<html lang="en">
            |<head>
            |  <meta charset="utf-8">
            |  <meta name="viewport" content="width=device-width, initial-scale=1">
            |  <meta name="robots" content="noindex">
            |  <title>Generated apps · $title</title>
            |  <style>
            |    :root{color-scheme:light dark;font:16px system-ui,sans-serif}
            |    body{margin:0 auto;padding:2rem 1rem;max-width:48rem;line-height:1.5}
            |    h1{font-size:1.8rem} ul{padding:0;list-style:none}
            |    li{margin:.75rem 0} a{display:block;padding:1rem;border:1px solid #8886;border-radius:.75rem;color:inherit;text-decoration:none}
            |    a:focus-visible{outline:3px solid #4c9ffe;outline-offset:2px}
            |  </style>
            |</head>
            |<body>
            |  <main>
            |    <h1>Generated apps</h1>
            |    <p>Apps built for $title.</p>
            |    $appList
            |    <p><a href="/">Back to the business app</a></p>
            |  </main>
            |</body>
            |</html>
        """.trimMargin()
    }

    private fun escapeHtml(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&#39;")
}
