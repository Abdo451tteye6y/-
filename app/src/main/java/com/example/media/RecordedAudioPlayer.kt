package com.example.media

import android.media.MediaPlayer
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

data class RecordedPlaybackState(
    val activeLectureId: String? = null,
    val title: String = "",
    val audioFilePath: String = "",
    val isPlaying: Boolean = false,
    val currentPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val speed: Float = 1.0f,
    val error: String? = null
) {
    val isActive: Boolean get() = activeLectureId != null && audioFilePath.isNotBlank()
}

class RecordedAudioPlayer {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(RecordedPlaybackState())
    val state: StateFlow<RecordedPlaybackState> = _state.asStateFlow()

    private var mediaPlayer: MediaPlayer? = null
    private var progressJob: Job? = null

    fun togglePlay(lectureId: String, title: String, audioFilePath: String) {
        val current = _state.value
        if (current.activeLectureId == lectureId && current.audioFilePath == audioFilePath && mediaPlayer != null) {
            if (current.isPlaying) {
                pause()
            } else {
                resume()
            }
            return
        }

        val file = File(audioFilePath)
        if (!file.exists() || file.length() <= 0L) {
            _state.value = RecordedPlaybackState(
                activeLectureId = lectureId,
                title = title,
                audioFilePath = audioFilePath,
                error = "ملف التسجيل الصوتي غير موجود على الجهاز."
            )
            return
        }

        stopPlayerInternal()
        try {
            val mp = MediaPlayer().apply {
                setDataSource(file.absolutePath)
                prepare()
                applyPlaybackSpeed(this, _state.value.speed)
                setOnCompletionListener {
                    progressJob?.cancel()
                    _state.value = _state.value.copy(
                        isPlaying = false,
                        currentPositionMs = 0L
                    )
                    runCatching { seekTo(0) }
                }
                start()
            }
            mediaPlayer = mp
            _state.value = RecordedPlaybackState(
                activeLectureId = lectureId,
                title = title,
                audioFilePath = audioFilePath,
                isPlaying = true,
                currentPositionMs = 0L,
                durationMs = mp.duration.toLong().coerceAtLeast(0L),
                speed = _state.value.speed,
                error = null
            )
            startProgressTicker()
        } catch (e: Exception) {
            stopPlayerInternal()
            _state.value = RecordedPlaybackState(
                activeLectureId = lectureId,
                title = title,
                audioFilePath = audioFilePath,
                error = e.localizedMessage ?: "تعذر تشغيل التسجيل الصوتي."
            )
        }
    }

    fun pause() {
        val mp = mediaPlayer ?: return
        if (mp.isPlaying) {
            mp.pause()
        }
        progressJob?.cancel()
        _state.value = _state.value.copy(
            isPlaying = false,
            currentPositionMs = runCatching { mp.currentPosition.toLong() }.getOrDefault(_state.value.currentPositionMs)
        )
    }

    fun resume() {
        val mp = mediaPlayer ?: return
        if (!mp.isPlaying) {
            applyPlaybackSpeed(mp, _state.value.speed)
            mp.start()
        }
        _state.value = _state.value.copy(isPlaying = true, error = null)
        startProgressTicker()
    }

    fun seekTo(positionMs: Long) {
        val mp = mediaPlayer ?: return
        val clamped = positionMs.coerceIn(0L, _state.value.durationMs.coerceAtLeast(0L))
        runCatching { mp.seekTo(clamped.toInt()) }
        _state.value = _state.value.copy(currentPositionMs = clamped)
    }

    fun skipBy(deltaMs: Long) {
        val current = _state.value
        if (!current.isActive) return
        seekTo(current.currentPositionMs + deltaMs)
    }

    fun cycleSpeed() {
        val current = _state.value
        val nextSpeed = when (current.speed) {
            1.0f -> 1.5f
            1.5f -> 2.0f
            else -> 1.0f
        }
        _state.value = current.copy(speed = nextSpeed)
        mediaPlayer?.let { mp ->
            applyPlaybackSpeed(mp, nextSpeed)
        }
    }

    fun stopAndClose() {
        stopPlayerInternal()
        _state.value = RecordedPlaybackState(speed = _state.value.speed)
    }

    fun release() {
        stopPlayerInternal()
        scope.cancel()
    }

    private fun applyPlaybackSpeed(mp: MediaPlayer, speed: Float) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            runCatching {
                val params = mp.playbackParams
                params.speed = speed
                mp.playbackParams = params
            }
        }
    }

    private fun startProgressTicker() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (isActive) {
                val mp = mediaPlayer
                if (mp != null && _state.value.isPlaying) {
                    val pos = runCatching { mp.currentPosition.toLong() }.getOrDefault(_state.value.currentPositionMs)
                    val dur = runCatching { mp.duration.toLong() }.getOrDefault(_state.value.durationMs)
                    _state.value = _state.value.copy(
                        currentPositionMs = pos.coerceAtLeast(0L),
                        durationMs = dur.coerceAtLeast(0L)
                    )
                }
                delay(250L)
            }
        }
    }

    private fun stopPlayerInternal() {
        progressJob?.cancel()
        progressJob = null
        runCatching {
            mediaPlayer?.stop()
        }
        runCatching {
            mediaPlayer?.release()
        }
        mediaPlayer = null
    }
}
