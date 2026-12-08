package com.example.media

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.example.data.model.PodcastTurn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Locale

data class AudioPlaybackState(
    val activeItemId: String? = null,
    val title: String = "",
    val turns: List<PodcastTurn> = emptyList(),
    val currentIndex: Int = 0,
    val isPlaying: Boolean = false,
    val speed: Float = 1.0f,
    val isReady: Boolean = false
) {
    val isActive: Boolean get() = activeItemId != null && turns.isNotEmpty()
    val currentTurn: PodcastTurn? get() = turns.getOrNull(currentIndex)
}

class AudioOverviewPlayer(context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(AudioPlaybackState())
    val state: StateFlow<AudioPlaybackState> = _state.asStateFlow()

    private var tts: TextToSpeech? = null
    private var ttsInitialized = false
    private var pendingAutoPlay = false

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val engine = tts
                if (engine != null) {
                    val arLocale = Locale.forLanguageTag("ar-EG")
                    val res = engine.setLanguage(arLocale)
                    if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                        engine.setLanguage(Locale.forLanguageTag("ar"))
                    }
                    engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {}
                        override fun onError(utteranceId: String?) {}
                        override fun onDone(utteranceId: String?) {
                            scope.launch {
                                onTurnFinished(utteranceId)
                            }
                        }
                    })
                    ttsInitialized = true
                    _state.value = _state.value.copy(isReady = true)
                    if (pendingAutoPlay) {
                        pendingAutoPlay = false
                        speakCurrentTurn()
                    }
                }
            }
        }
    }

    fun startPlayback(itemId: String, title: String, turns: List<PodcastTurn>) {
        if (turns.isEmpty()) return
        tts?.stop()
        _state.value = _state.value.copy(
            activeItemId = itemId,
            title = title,
            turns = turns,
            currentIndex = 0,
            isPlaying = true
        )
        if (ttsInitialized) {
            speakCurrentTurn()
        } else {
            pendingAutoPlay = true
        }
    }

    fun togglePlayPause() {
        val current = _state.value
        if (!current.isActive) return
        if (current.isPlaying) {
            tts?.stop()
            pendingAutoPlay = false
            _state.value = current.copy(isPlaying = false)
        } else {
            _state.value = current.copy(isPlaying = true)
            if (ttsInitialized) {
                speakCurrentTurn()
            } else {
                pendingAutoPlay = true
            }
        }
    }

    fun cycleSpeed() {
        val current = _state.value
        val nextSpeed = when (current.speed) {
            1.0f -> 1.5f
            1.5f -> 2.0f
            else -> 1.0f
        }
        _state.value = current.copy(speed = nextSpeed)
        tts?.setSpeechRate(nextSpeed)
        if (current.isPlaying && ttsInitialized) {
            tts?.stop()
            speakCurrentTurn()
        }
    }

    fun skipNext() {
        val current = _state.value
        if (!current.isActive || current.currentIndex >= current.turns.lastIndex) return
        tts?.stop()
        _state.value = current.copy(currentIndex = current.currentIndex + 1, isPlaying = true)
        if (ttsInitialized) speakCurrentTurn()
    }

    fun skipPrevious() {
        val current = _state.value
        if (!current.isActive || current.currentIndex <= 0) return
        tts?.stop()
        _state.value = current.copy(currentIndex = current.currentIndex - 1, isPlaying = true)
        if (ttsInitialized) speakCurrentTurn()
    }

    fun stopAndClose() {
        pendingAutoPlay = false
        tts?.stop()
        _state.value = AudioPlaybackState(isReady = ttsInitialized, speed = _state.value.speed)
    }

    fun release() {
        pendingAutoPlay = false
        tts?.stop()
        tts?.shutdown()
        tts = null
        scope.cancel()
    }

    private fun onTurnFinished(utteranceId: String?) {
        val current = _state.value
        if (!current.isPlaying) return
        val expectedId = "turn_${current.currentIndex}"
        if (utteranceId != null && utteranceId != expectedId) return

        if (current.currentIndex < current.turns.lastIndex) {
            _state.value = current.copy(currentIndex = current.currentIndex + 1)
            speakCurrentTurn()
        } else {
            _state.value = current.copy(isPlaying = false, currentIndex = 0)
        }
    }

    private fun speakCurrentTurn() {
        val current = _state.value
        val turn = current.currentTurn ?: return
        val engine = tts ?: return
        engine.setSpeechRate(current.speed)
        engine.setPitch(if (turn.speaker.contains("سائل") || turn.speaker.contains("طالب")) 1.06f else 0.96f)
        engine.speak(turn.line, TextToSpeech.QUEUE_FLUSH, null, "turn_${current.currentIndex}")
    }
}
