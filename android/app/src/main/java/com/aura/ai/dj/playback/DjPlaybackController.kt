package com.aura.ai.dj.playback

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import com.aura.ai.dj.domain.Track
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

data class DjPlaybackState(
    val queue: List<Track> = emptyList(),
    val index: Int = -1,
    val isPlaying: Boolean = false,
    val isPreparing: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val error: String? = null,
) {
    val currentTrack: Track? get() = queue.getOrNull(index)
}

/** A small, real local-file player for DJ sets; source audio remains on the device. */
@Singleton
class DjPlaybackController @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    private val _state = MutableStateFlow(DjPlaybackState())
    val state: StateFlow<DjPlaybackState> = _state.asStateFlow()
    private var player: MediaPlayer? = null
    private var generation = 0

    fun playQueue(tracks: List<Track>) {
        if (tracks.isEmpty()) {
            stop()
            _state.value = DjPlaybackState(error = "No playable audio files were found in the selected music folder.")
            return
        }
        _state.value = DjPlaybackState(queue = tracks)
        playAt(0)
    }

    fun togglePlayback() {
        val current = player ?: return
        runCatching {
            if (current.isPlaying) {
                current.pause()
                _state.value = _state.value.copy(isPlaying = false, positionMs = current.currentPosition.toLong())
            } else {
                current.start()
                _state.value = _state.value.copy(isPlaying = true)
            }
        }.onFailure { _state.value = _state.value.copy(error = it.message ?: "Playback could not be changed.") }
    }

    fun next() {
        val nextIndex = _state.value.index + 1
        if (nextIndex in _state.value.queue.indices) playAt(nextIndex)
        else _state.value = _state.value.copy(isPlaying = false, error = "You reached the end of the DJ set.")
    }

    fun previous() {
        val previousIndex = (_state.value.index - 1).coerceAtLeast(0)
        if (_state.value.queue.isNotEmpty()) playAt(previousIndex)
    }

    fun stop() {
        generation++
        runCatching { player?.stop() }
        runCatching { player?.release() }
        player = null
        _state.value = DjPlaybackState()
    }

    fun refreshPosition() {
        val current = player ?: return
        runCatching {
            if (current.isPlaying) {
                _state.value = _state.value.copy(
                    positionMs = current.currentPosition.toLong(),
                    durationMs = current.duration.toLong(),
                )
            }
        }
    }

    private fun playAt(index: Int) {
        val currentState = _state.value
        val track = currentState.queue.getOrNull(index) ?: return
        val token = ++generation
        runCatching { player?.release() }
        player = null
        _state.value = currentState.copy(index = index, isPlaying = false, isPreparing = true, positionMs = 0, durationMs = track.duration, error = null)

        runCatching {
            MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build(),
                )
                setDataSource(context, Uri.parse(track.id))
                setOnPreparedListener { prepared ->
                    if (token != generation) {
                        prepared.release()
                        return@setOnPreparedListener
                    }
                    player = prepared
                    _state.value = _state.value.copy(isPreparing = false, isPlaying = true, durationMs = prepared.duration.toLong())
                    prepared.start()
                }
                setOnCompletionListener { completed ->
                    if (token == generation) next()
                    else completed.release()
                }
                setOnErrorListener { failed, _, _ ->
                    if (token == generation) {
                        failed.release()
                        player = null
                        _state.value = _state.value.copy(isPlaying = false, isPreparing = false, error = "Could not play ${track.title}. The file may have moved or the audio format may not be supported.")
                    }
                    true
                }
                prepareAsync()
                player = this
            }
        }.onFailure {
            runCatching { player?.release() }
            player = null
            _state.value = _state.value.copy(isPlaying = false, isPreparing = false, error = it.message ?: "Could not open ${track.title}.")
        }
    }
}
