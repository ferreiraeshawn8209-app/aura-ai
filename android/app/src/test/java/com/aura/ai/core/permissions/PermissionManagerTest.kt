package com.aura.ai.core.permissions

import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mock
import org.mockito.junit.MockitoJUnitRunner
import org.mockito.Mockito.`when`
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(MockitoJUnitRunner::class)
class PermissionManagerTest {
    @Mock
    private lateinit var mockContext: Context

    private lateinit var permissionManager: PermissionManager
    private val grantedPermissions = mutableSetOf<String>()

    @Before
    fun setup() {
        permissionManager = PermissionManager(mockContext) { _, permission -> permission in grantedPermissions }
    }

    @Test
    fun testHasPermission() {
        grantedPermissions += android.Manifest.permission.RECORD_AUDIO
        assertTrue(permissionManager.hasRecordAudioPermission())
        grantedPermissions.clear()
        assertFalse(permissionManager.hasRecordAudioPermission())
    }

    @Test
    fun testGetMissingPermissions() {
        val requiredPermissions = listOf(
            android.Manifest.permission.RECORD_AUDIO,
            android.Manifest.permission.INTERNET
        )
        grantedPermissions += android.Manifest.permission.RECORD_AUDIO
        val missing = permissionManager.getMissingPermissions(requiredPermissions)
        assertEquals(listOf(android.Manifest.permission.INTERNET), missing)
    }
}
