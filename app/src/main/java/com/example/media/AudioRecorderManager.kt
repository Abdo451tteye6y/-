package com.example.media

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import java.io.File

class AudioRecorderManager(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null
    private var segmentStartMs: Long = 0L
    private var accumulatedMs: Long = 0L
    private var paused: Boolean = false

    val isPaused: Boolean
        get() = paused

    fun startRecording(): Result<File> = runCatching {
        stopSilently()
        val recordingsDir = File(context.applicationContext.filesDir, "offline_recordings").apply {
            if (!exists()) mkdirs()
        }
        val file = File(recordingsDir, "lecture_rec_${System.currentTimeMillis()}.m4a")
        val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }
        mr.setAudioSource(MediaRecorder.AudioSource.MIC)
        mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
        mr.setAudioEncodingBitRate(64_000)
        mr.setAudioSamplingRate(44_100)
        mr.setOutputFile(file.absolutePath)
        mr.prepare()
        mr.start()
        recorder = mr
        outputFile = file
        accumulatedMs = 0L
        segmentStartMs = System.currentTimeMillis()
        paused = false
        file
    }

    fun pauseRecording(): Boolean {
        if (paused || recorder == null) return false
        return try {
            recorder?.pause()
            accumulatedMs += (System.currentTimeMillis() - segmentStartMs).coerceAtLeast(0L)
            paused = true
            true
        } catch (_: Exception) {
            false
        }
    }

    fun resumeRecording(): Boolean {
        if (!paused || recorder == null) return false
        return try {
            recorder?.resume()
            segmentStartMs = System.currentTimeMillis()
            paused = false
            true
        } catch (_: Exception) {
            false
        }
    }

    fun getMaxAmplitudeNormalized(): Float {
        if (paused) return 0.06f
        return try {
            val amp = recorder?.maxAmplitude ?: 0
            (amp / 32767f).coerceIn(0.06f, 1f)
        } catch (_: Exception) {
            0.06f
        }
    }

    fun stopRecording(): Pair<File, Long>? {
        val file = outputFile
        val totalMs = accumulatedMs + if (paused) 0L else (System.currentTimeMillis() - segmentStartMs).coerceAtLeast(0L)
        val durationSec = (totalMs / 1000L).coerceAtLeast(1L)
        return try {
            recorder?.apply {
                stop()
                release()
            }
            recorder = null
            outputFile = null
            paused = false
            accumulatedMs = 0L
            if (file != null && file.exists() && file.length() > 0L) {
                file to durationSec
            } else {
                null
            }
        } catch (_: Exception) {
            stopSilently()
            null
        }
    }

    fun stopSilently() {
        try {
            recorder?.release()
        } catch (_: Exception) {
        } finally {
            recorder = null
            paused = false
            accumulatedMs = 0L
        }
    }
}
