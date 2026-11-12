package com.aura.ai.androidcontrol.device

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

interface PhoneHardwareController {
    fun setFlashlight(enabled: Boolean)
    fun getMediaVolumePercent(): Int
    fun setMediaVolumePercent(percent: Int): Int
}

/** Controls supported phone hardware using public Android APIs and the user's granted permissions. */
@Singleton
class AndroidPhoneHardwareController @Inject constructor(
    @ApplicationContext private val context: Context,
) : PhoneHardwareController {
    override fun setFlashlight(enabled: Boolean) {
        if (context.checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            throw SecurityException("Enable flashlight access in More > Assistant access. Android uses its Camera permission for the LED; Aura does not capture photos or video.")
        }

        val cameraManager = context.getSystemService(CameraManager::class.java)
            ?: throw IllegalStateException("Android's camera control service is unavailable.")
        val cameraId = cameraManager.cameraIdList.firstOrNull { id ->
            cameraManager.getCameraCharacteristics(id)
                .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        } ?: throw IllegalStateException("This phone does not expose a controllable flashlight.")

        cameraManager.setTorchMode(cameraId, enabled)
    }

    override fun getMediaVolumePercent(): Int {
        val audioManager = audioManager()
        val minimum = mediaVolumeMinimum(audioManager)
        val maximum = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        if (maximum <= minimum) return 0
        val current = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        return ((current - minimum) * 100f / (maximum - minimum)).roundToInt().coerceIn(0, 100)
    }

    override fun setMediaVolumePercent(percent: Int): Int {
        require(percent in 0..100) { "Choose a media volume from 0 to 100 percent." }
        val audioManager = audioManager()
        check(!audioManager.isVolumeFixed) { "This phone's media volume is fixed by its audio policy." }

        val minimum = mediaVolumeMinimum(audioManager)
        val maximum = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        check(maximum >= minimum) { "Android did not report a usable media volume range." }
        val level = minimum + ((maximum - minimum) * percent / 100f).roundToInt()
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, level, AudioManager.FLAG_SHOW_UI)
        return getMediaVolumePercent()
    }

    private fun audioManager(): AudioManager = context.getSystemService(AudioManager::class.java)
        ?: throw IllegalStateException("Android's audio control service is unavailable.")

    private fun mediaVolumeMinimum(audioManager: AudioManager): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) audioManager.getStreamMinVolume(AudioManager.STREAM_MUSIC) else 0
}
