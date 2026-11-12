package com.aura.ai.agent.tool

import com.aura.ai.data.settings.SettingsRepository
import com.aura.ai.data.settings.T1000Settings
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

class WindowsDesktopAgentClientTest {
    @Test
    fun connectionReadsSavedPcModelsOverTheAuthenticatedWindowsRoute() = runBlocking {
        var captured: Request? = null
        val client = client(
            body = """{"apps":["VirtualDJ"],"windows":[{"title":"VirtualDJ","processName":"VirtualDJ"}],"savedOllamaModels":["qwen3:1.7b","qwen3:4b-q4_K_M"]}""",
            capture = { captured = it },
        )

        val result = WindowsDesktopAgentClient(mock<SettingsRepository>(), client)
            .testConnection("192.168.1.20", 3002, "0123456789abcdef0123456789abcdef")

        assertTrue(result.exceptionOrNull()?.stackTraceToString() ?: "Connection should succeed", result.isSuccess)
        assertTrue(result.getOrThrow().contains("Saved Ollama model files: qwen3:1.7b, qwen3:4b-q4_K_M"))
        assertTrue(result.getOrThrow().contains("Start local server on paired PC"))
        assertEquals("GET", captured?.method)
        assertEquals("/api/windows-control", captured?.url?.encodedPath)
        assertEquals("Bearer 0123456789abcdef0123456789abcdef", captured?.header("Authorization"))
    }

    @Test
    fun olderPcResponseWithoutTheModelFieldDoesNotClaimThereAreNoModels() = runBlocking {
        val client = client(body = """{"apps":[],"windows":[]}""")

        val result = WindowsDesktopAgentClient(mock<SettingsRepository>(), client)
            .testConnection("192.168.1.20", 3002, "0123456789abcdef0123456789abcdef")

        assertTrue(result.exceptionOrNull()?.stackTraceToString() ?: "Connection should succeed", result.isSuccess)
        assertTrue(result.getOrThrow().contains("Saved-model status isn't available"))
        assertFalse(result.getOrThrow().contains("No saved Ollama model files were found"))
    }

    @Test
    fun connectionTestRejectsResponsesMissingRequiredInventoryLists() = runBlocking {
        val missingApps = WindowsDesktopAgentClient(mock<SettingsRepository>(), client(
            body = """{"windows":[]}""",
        )).testConnection("192.168.1.20", 3002, "0123456789abcdef0123456789abcdef")
        val missingWindows = WindowsDesktopAgentClient(mock<SettingsRepository>(), client(
            body = """{"apps":[]}""",
        )).testConnection("192.168.1.20", 3002, "0123456789abcdef0123456789abcdef")

        assertTrue(missingApps.isFailure)
        assertEquals("The PC returned an invalid connection-test response.", missingApps.exceptionOrNull()?.message)
        assertTrue(missingWindows.isFailure)
        assertEquals("The PC returned an invalid connection-test response.", missingWindows.exceptionOrNull()?.message)
    }

    @Test
    fun failedPcActionReturnsFailureInsteadOfClaimingTheAppOpened() = runBlocking {
        val settings = pairedSettings()
        val client = client(
            body = """{"error":"The PC is unavailable."}""",
            code = 503,
        )

        val result = WindowsDesktopAgentClient(settings, client).perform("open_app", appName = "VirtualDJ")

        assertTrue(result.isFailure)
        assertEquals("The PC is unavailable.", result.exceptionOrNull()?.message)
    }

    @Test
    fun successfulPcActionReturnsTheConfirmedApplicationName() = runBlocking {
        val result = WindowsDesktopAgentClient(pairedSettings(), client(
            body = """{"opened":"VirtualDJ"}""",
        )).perform("open_app", appName = "VirtualDJ")

        assertTrue(result.exceptionOrNull()?.stackTraceToString() ?: "The PC action should succeed", result.isSuccess)
        assertEquals("Opened VirtualDJ on the PC.", result.getOrThrow())
    }

    @Test
    fun pcResponseWithoutActionConfirmationIsNotReportedAsSuccess() = runBlocking {
        val result = WindowsDesktopAgentClient(pairedSettings(), client(
            body = """{"apps":["VirtualDJ"]}""",
        )).perform("open_app", appName = "VirtualDJ")

        assertTrue(result.isFailure)
        assertEquals("The PC did not confirm that it opened VirtualDJ.", result.exceptionOrNull()?.message)
    }

    @Test
    fun successfulWindowFocusReturnsTheConfirmedTitle() = runBlocking {
        val result = WindowsDesktopAgentClient(pairedSettings(), client(
            body = """{"focused":"VirtualDJ - Deck 1"}""",
        )).perform("focus_window", windowTitle = "VirtualDJ")

        assertTrue(result.isSuccess)
        assertEquals("Brought VirtualDJ - Deck 1 to the front.", result.getOrThrow())
    }

    @Test
    fun windowFocusRequiresPcConfirmation() = runBlocking {
        val result = WindowsDesktopAgentClient(pairedSettings(), client(
            body = """{"windows":[{"title":"VirtualDJ - Deck 1"}]}""",
        )).perform("focus_window", windowTitle = "VirtualDJ")

        assertTrue(result.isFailure)
        assertEquals("The PC did not confirm that it focused VirtualDJ.", result.exceptionOrNull()?.message)
    }

    @Test
    fun appListingRejectsAResponseWithoutTheAppsField() = runBlocking {
        val result = WindowsDesktopAgentClient(pairedSettings(), client(
            body = """{"windows":[]}""",
        )).perform("list_apps")

        assertTrue(result.isFailure)
        assertEquals("The PC returned an invalid app-list response.", result.exceptionOrNull()?.message)
    }

    @Test
    fun appListingReturnsAppsConfirmedByThePc() = runBlocking {
        val result = WindowsDesktopAgentClient(pairedSettings(), client(
            body = """{"apps":["VirtualDJ","Chrome"]}""",
        )).perform("list_apps")

        assertTrue(result.isSuccess)
        assertEquals("Apps on the PC:\nVirtualDJ\nChrome", result.getOrThrow())
    }

    @Test
    fun windowListingRejectsAResponseWithoutTheWindowsField() = runBlocking {
        val result = WindowsDesktopAgentClient(pairedSettings(), client(
            body = """{"apps":[]}""",
        )).perform("list_windows")

        assertTrue(result.isFailure)
        assertEquals("The PC returned an invalid window-list response.", result.exceptionOrNull()?.message)
    }

    @Test
    fun inspectionRequiresPcWindowAndControlsData() = runBlocking {
        val missingTitle = WindowsDesktopAgentClient(pairedSettings(), client(
            body = """{"controls":[]}""",
        )).perform("inspect_window", windowTitle = "VirtualDJ")
        val missingControls = WindowsDesktopAgentClient(pairedSettings(), client(
            body = """{"title":"VirtualDJ"}""",
        )).perform("inspect_window", windowTitle = "VirtualDJ")

        assertTrue(missingTitle.isFailure)
        assertEquals("The PC did not confirm which window it inspected.", missingTitle.exceptionOrNull()?.message)
        assertTrue(missingControls.isFailure)
        assertEquals("The PC returned an invalid window-inspection response.", missingControls.exceptionOrNull()?.message)
    }

    @Test
    fun successfulInspectionReturnsConfirmedWindowControls() = runBlocking {
        val result = WindowsDesktopAgentClient(pairedSettings(), client(
            body = """{"title":"VirtualDJ","controls":[{"type":"Button","name":"Play"}],"note":"Read-only inspection."}""",
        )).perform("inspect_window", windowTitle = "VirtualDJ")

        assertTrue(result.isSuccess)
        assertEquals("VirtualDJ controls:\nButton: Play\nRead-only inspection.", result.getOrThrow())
    }

    @Test
    fun pairedPcHelperResponseBuildsThePhoneReachableModelUrl() = runBlocking {
        val result = WindowsDesktopAgentClient(mock<SettingsRepository>(), client(
            body = """{"started":true,"alreadyRunning":false,"ready":true,"host":"192.168.1.20","port":11435}""",
        )).startLocalOllamaHelper(
            host = "192.168.1.20",
            port = 3002,
            token = "0123456789abcdef0123456789abcdef",
        )

        assertTrue(result.exceptionOrNull()?.stackTraceToString() ?: "The PC helper response should be accepted", result.isSuccess)
        assertEquals("http://192.168.1.20:11435", result.getOrThrow().url)
        assertTrue(result.getOrThrow().ready)
        assertFalse(result.getOrThrow().alreadyRunning)
    }

    private fun pairedSettings(): SettingsRepository = mock<SettingsRepository>().also { settings ->
        whenever(settings.settings).thenReturn(
            flowOf(T1000Settings(windowsAgentHost = "192.168.1.20", windowsAgentPort = 3002)),
        )
        whenever(settings.windowsAgentToken()).thenReturn("0123456789abcdef0123456789abcdef")
    }

    private fun client(body: String, code: Int = 200, capture: (Request) -> Unit = {}): OkHttpClient =
        OkHttpClient.Builder()
            .addInterceptor { chain ->
                val request = chain.request()
                capture(request)
                Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(code)
                    .message(if (code == 200) "OK" else "Error")
                    .body(body.toResponseBody("application/json; charset=utf-8".toMediaType()))
                    .build()
            }
            .build()
}
