package com.aura.ai.coding.data.repository

import com.aura.ai.core.security.SecureStorage
import com.aura.ai.data.settings.SettingsRepository
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.MediaType.Companion.toMediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

class GitHubCompareRefsTest {
    @Test
    fun comparesExactRefsAndReturnsBoundedReviewablePatch() = runBlocking {
        val captured = AtomicReference<Request>()
        val repo = repository(captured) {
            """{"status":"ahead","ahead_by":2,"behind_by":0,"total_commits":2,"html_url":"https://github.com/aura/app/compare/main...feature%2Fvoice","files":[{"filename":"app/src/Main.kt","status":"modified","additions":1,"deletions":1,"patch":"@@ -1 +1 @@\n-old\n+new"}]}"""
        }

        val result = repo.getGitDiff("aura", "app", "main", "feature/voice").getOrThrow()

        assertEquals("/repos/aura/app/compare/main...feature%2Fvoice", captured.get().url.encodedPath)
        assertEquals("100", captured.get().url.queryParameter("per_page"))
        assertEquals("Bearer unit-test-token", captured.get().header("Authorization"))
        assertTrue(result.contains("ahead; 2 commit(s); 2 ahead, 0 behind"))
        assertTrue(result.contains("app/src/Main.kt (modified; +1/-1)"))
        assertTrue(result.contains("-old\n+new"))
        assertTrue(result.contains("untrusted repository content"))
    }

    @Test
    fun rejectsInvalidOrIdenticalRefsBeforeMakingARequest() = runBlocking {
        val requestCount = AtomicInteger()
        val repo = repository(AtomicReference()) {
            requestCount.incrementAndGet()
            "{}"
        }

        assertFalse(repo.getGitDiff("aura", "app", "main", "main").isSuccess)
        assertFalse(repo.getGitDiff("aura", "app", "main\nGET /user", "feature").isSuccess)
        assertEquals(0, requestCount.get())
    }

    @Test
    fun limitsPatchOutputAndClearlyMarksOmittedFiles() = runBlocking {
        val captured = AtomicReference<Request>()
        val largePatch = "+x".repeat(20_000)
        val repo = repository(captured) {
            """{"status":"ahead","ahead_by":1,"behind_by":0,"total_commits":1,"files":[{"filename":"large.txt","status":"modified","additions":20000,"deletions":0,"patch":"$largePatch"},{"filename":"second.txt","status":"added","additions":1,"deletions":0,"patch":"+second"}]}"""
        }

        val result = repo.getGitDiff("aura", "app", "main", "feature").getOrThrow()

        assertTrue(result.length <= 24_000)
        assertTrue(result.contains("Diff output limited to 1 of 2 returned files."))
        assertFalse(result.contains("+second"))
    }

    private fun repository(captured: AtomicReference<Request>, payload: () -> String): GitHubCodingRepository {
        val storage = mock<SecureStorage>()
        whenever(storage.getSecret(SettingsRepository.GITHUB_TOKEN)).thenReturn("unit-test-token")
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            captured.set(request)
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(payload().toResponseBody("application/json".toMediaType()))
                .build()
        }.build()
        return GitHubCodingRepository(client, Json { ignoreUnknownKeys = true }, storage)
    }
}
