package com.aura.ai.coding.data.repository

import com.aura.ai.coding.domain.GitHubFileChange
import com.aura.ai.core.security.SecureStorage
import com.aura.ai.data.settings.SettingsRepository
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.MediaType.Companion.toMediaType
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import java.util.Base64
import java.util.concurrent.atomic.AtomicInteger

class GitHubCodeChangePullRequestTest {
    @Test
    fun createsAFeatureBranchAndReviewPullRequestForExactFileChanges() = runBlocking {
        val requests = mutableListOf<Request>()
        val repository = repository(requests) { request ->
            when {
                request.method == "GET" && request.url.encodedPath == REPOSITORY_PATH ->
                    200 to """{"owner":{"login":"acme"},"name":"app","html_url":"https://github.com/acme/app","default_branch":"main","description":null}"""
                request.method == "GET" && request.url.encodedPath == "$REPOSITORY_PATH/git/ref/heads/main" ->
                    200 to """{"object":{"sha":"base-sha"}}"""
                request.method == "GET" && request.url.encodedPath == "$REPOSITORY_PATH/contents/app/New.kt" ->
                    404 to """{"message":"Not Found"}"""
                request.method == "GET" && request.url.encodedPath == "$REPOSITORY_PATH/contents/README.md" ->
                    200 to contentFile("readme-sha", "old readme")
                request.method == "GET" && request.url.encodedPath == "$REPOSITORY_PATH/contents/docs/old.md" ->
                    200 to contentFile("old-doc-sha", "old doc")
                request.method == "POST" && request.url.encodedPath == "$REPOSITORY_PATH/git/refs" ->
                    201 to """{"ref":"refs/heads/aura/code-update-source-12345678"}"""
                request.method == "PUT" && request.url.encodedPath == "$REPOSITORY_PATH/contents/app/New.kt" ->
                    201 to "{}"
                request.method == "PUT" && request.url.encodedPath == "$REPOSITORY_PATH/contents/README.md" ->
                    200 to "{}"
                request.method == "DELETE" && request.url.encodedPath == "$REPOSITORY_PATH/contents/docs/old.md" ->
                    200 to "{}"
                request.method == "POST" && request.url.encodedPath == "$REPOSITORY_PATH/pulls" ->
                    201 to """{"number":52,"html_url":"https://github.com/acme/app/pull/52"}"""
                else -> error("Unexpected GitHub request: ${request.method} ${request.url.encodedPath}")
            }
        }

        val result = repository.publishCodeChangesAsPullRequest(
            owner = "acme",
            repo = "app",
            baseBranch = null,
            title = "Update source",
            body = "Fix the feature and remove the retired file.",
            changes = listOf(
                GitHubFileChange("app/New.kt", "CREATE", "package demo\nclass New\n", "Add New.kt"),
                GitHubFileChange("README.md", "MODIFY", "updated readme", "Update docs"),
                GitHubFileChange("docs/old.md", "DELETE", commitMessage = "Remove old docs"),
            ),
        ).getOrThrow()

        assertTrue(result.contains("pull request #52"))
        assertTrue(result.contains("https://github.com/acme/app/pull/52"))

        val branchRequest = requests.single { it.method == "POST" && it.url.encodedPath == "$REPOSITORY_PATH/git/refs" }
        val branchRef = jsonString(branchRequest, "ref")
        assertTrue(branchRef.startsWith("refs/heads/aura/code-update-source-"))
        assertEquals("base-sha", jsonString(branchRequest, "sha"))

        val fileWrites = requests.filter { it.url.encodedPath.startsWith("$REPOSITORY_PATH/contents/") && it.method != "GET" }
        assertEquals(3, fileWrites.size)
        fileWrites.forEach { assertEquals(branchRef.removePrefix("refs/heads/"), jsonString(it, "branch")) }
        val createRequest = fileWrites.single { it.method == "PUT" && it.url.encodedPath.endsWith("New.kt") }
        assertEquals(Base64.getEncoder().encodeToString("package demo\nclass New\n".toByteArray()), jsonString(createRequest, "content"))
        val modifyRequest = fileWrites.single { it.url.encodedPath.endsWith("README.md") }
        assertEquals("readme-sha", jsonString(modifyRequest, "sha"))
        val deleteRequest = fileWrites.single { it.method == "DELETE" }
        assertEquals("old-doc-sha", jsonString(deleteRequest, "sha"))

        val pullRequest = requests.single { it.method == "POST" && it.url.encodedPath == "$REPOSITORY_PATH/pulls" }
        assertEquals(branchRef.removePrefix("refs/heads/"), jsonString(pullRequest, "head"))
        assertEquals("main", jsonString(pullRequest, "base"))
        assertTrue(requests.all { it.header("Authorization") == "Bearer unit-test-token" })
    }

    @Test
    fun invalidPathsAndMissingModifyTargetsAreRejectedBeforeAnyWrite() = runBlocking {
        val requests = mutableListOf<Request>()
        val missingFileRepository = repository(requests) { request ->
            when {
                request.method == "GET" && request.url.encodedPath == REPOSITORY_PATH ->
                    200 to """{"owner":{"login":"acme"},"name":"app","html_url":"https://github.com/acme/app","default_branch":"main"}"""
                request.method == "GET" && request.url.encodedPath == "$REPOSITORY_PATH/git/ref/heads/main" ->
                    200 to """{"object":{"sha":"base-sha"}}"""
                request.method == "GET" && request.url.encodedPath == "$REPOSITORY_PATH/contents/missing.kt" ->
                    404 to """{"message":"Not Found"}"""
                else -> error("Unexpected GitHub request: ${request.method} ${request.url.encodedPath}")
            }
        }

        val invalidPath = missingFileRepository.publishCodeChangesAsPullRequest(
            "acme", "app", null, "Bad path", "", listOf(GitHubFileChange("../secret.txt", "CREATE", "x")),
        )
        assertFalse(invalidPath.isSuccess)
        assertTrue(requests.isEmpty())

        val missingTarget = missingFileRepository.publishCodeChangesAsPullRequest(
            "acme", "app", null, "Modify missing", "", listOf(GitHubFileChange("missing.kt", "MODIFY", "replacement")),
        )
        assertFalse(missingTarget.isSuccess)
        assertTrue(requests.none { it.method in setOf("POST", "PUT", "DELETE") })
    }

    @Test
    fun refusesEmptyAndOversizedChangeRequestsBeforeNetworkAccess() = runBlocking {
        val requestCount = AtomicInteger()
        val repository = repository(mutableListOf()) {
            requestCount.incrementAndGet()
            error("Invalid change request must not contact GitHub")
        }

        assertFalse(repository.publishCodeChangesAsPullRequest("acme", "app", null, "", "", emptyList()).isSuccess)
        assertFalse(
            repository.publishCodeChangesAsPullRequest(
                "acme", "app", null, "Too large", "", listOf(GitHubFileChange("big.kt", "CREATE", "x".repeat(350_001))),
            ).isSuccess,
        )
        assertEquals(0, requestCount.get())
    }

    @Test
    fun blocksCredentialFilesAndSecretValuesFromGitHubReadsAndPullRequests() = runBlocking {
        val requests = mutableListOf<Request>()
        val repository = repository(requests) { request ->
            when {
                request.method == "GET" && request.url.encodedPath == "$REPOSITORY_PATH/contents/src/config.kt" ->
                    200 to contentFile("config-sha", "private val API_KEY = \"real-secret-value-that-is-long-enough-to-trigger-the-check\"")
                else -> error("Unexpected GitHub request: ${request.method} ${request.url.encodedPath}")
            }
        }

        assertFalse(repository.readFile("acme", "app", ".env.local", "main").isSuccess)
        assertFalse(repository.readFile("acme", "app", "local.properties", "main").isSuccess)
        assertFalse(repository.readFile("acme", "app", "src/config.kt", "main").isSuccess)
        assertFalse(
            repository.publishCodeChangesAsPullRequest(
                "acme", "app", null, "Add secret", "", listOf(
                    GitHubFileChange("src/config.kt", "CREATE", "API_KEY=unquoted-secret-value-long-enough-to-trigger-the-check"),
                ),
            ).isSuccess,
        )
        assertTrue(requests.none { it.method in setOf("POST", "PUT", "DELETE") })
        assertTrue(requests.none { it.url.encodedPath.endsWith(".env.local") || it.url.encodedPath.endsWith("local.properties") })
    }

    private fun repository(requests: MutableList<Request>, respond: (Request) -> Pair<Int, String>): GitHubCodingRepository {
        val storage = mock<SecureStorage>()
        whenever(storage.getSecret(SettingsRepository.GITHUB_TOKEN)).thenReturn("unit-test-token")
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            requests += request
            val (code, payload) = respond(request)
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message(if (code in 200..299) "OK" else "Not Found")
                .body(payload.toResponseBody("application/json".toMediaType()))
                .build()
        }.build()
        return GitHubCodingRepository(client, Json { ignoreUnknownKeys = true }, storage)
    }

    private fun contentFile(sha: String, content: String): String =
        """{"sha":"$sha","encoding":"base64","content":"${Base64.getEncoder().encodeToString(content.toByteArray())}"}"""

    private fun bodyText(request: Request): String = Buffer().also { buffer -> request.body?.writeTo(buffer) }.readUtf8()

    private fun jsonString(request: Request, key: String): String =
        Json.parseToJsonElement(bodyText(request)).jsonObject[key]!!.jsonPrimitive.content

    private companion object {
        const val REPOSITORY_PATH = "/repos/acme/app"
    }
}
