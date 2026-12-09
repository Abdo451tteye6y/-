package com.example.media

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.example.data.model.PodcastTurn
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
import java.util.Locale

data class AudioPlaybackState(
    val activeItemId: String? = null,
    val title: String = "",
    val turns: List<PodcastTurn> = emptyList(),
    val currentIndex: Int = 0,
    val currentCharOffset: Int = 0,
    val isPlaying: Boolean = false,
    val speed: Float = 1.0f,
    val isReady: Boolean = false
) {
    val isActive: Boolean get() = activeItemId != null && turns.isNotEmpty()
    val currentTurn: PodcastTurn? get() = turns.getOrNull(currentIndex)
    val progressFraction: Float
        get() {
            if (turns.isEmpty()) return 0f
            val totalChars = turns.sumOf { it.line.length.coerceAtLeast(1) }.coerceAtLeast(1)
            val completedBefore = turns.take(currentIndex).sumOf { it.line.length.coerceAtLeast(1) }
            val currentLen = currentTurn?.line?.length?.coerceAtLeast(1) ?: 1
            val currentRead = currentCharOffset.coerceIn(0, currentLen)
            return ((completedBefore + currentRead).toFloat() / totalChars.toFloat()).coerceIn(0f, 1f)
        }
}

class AudioOverviewPlayer(context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(AudioPlaybackState())
    val state: StateFlow<AudioPlaybackState> = _state.asStateFlow()

    private var tts: TextToSpeech? = null
    private var ttsInitialized = false
    private var pendingAutoPlay = false
    private var utteranceSequence = 0L
    private var activeUtteranceId = ""
    private var progressJob: Job? = null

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
                        speakCurrentTurnFromOffset(_state.value.currentCharOffset)
                    }
                }
            }
        }
    }

    fun startPlayback(itemId: String, title: String, turns: List<PodcastTurn>) {
        if (turns.isEmpty()) return
        stopProgressTicker()
        tts?.stop()
        _state.value = _state.value.copy(
            activeItemId = itemId,
            title = title,
            turns = turns,
            currentIndex = 0,
            currentCharOffset = 0,
            isPlaying = true
        )
        if (ttsInitialized) {
            speakCurrentTurnFromOffset(0)
        } else {
            pendingAutoPlay = true
        }
    }

    fun togglePlayPause() {
        val current = _state.value
        if (!current.isActive) return
        if (current.isPlaying) {
            pendingAutoPlay = false
            activeUtteranceId = ""
            stopProgressTicker()
            tts?.stop()
            _state.value = current.copy(isPlaying = false)
        } else {
            val resumeOffset = snapToWordStart(
                current.currentTurn?.line.orEmpty(),
                current.currentCharOffset
            )
            _state.value = current.copy(isPlaying = true, currentCharOffset = resumeOffset)
            if (ttsInitialized) {
                speakCurrentTurnFromOffset(resumeOffset)
            } else {
                pendingAutoPlay = true
            }
        }
    }

    fun cycleSpeed() {
        val current = _state.value
        val nextSpeed = when (current.speed) {
            1.0f -> 1.25f
            1.25f -> 1.5f
            1.5f -> 2.0f
            else -> 1.0f
        }
        val resumeOffset = snapToWordStart(
            current.currentTurn?.line.orEmpty(),
            current.currentCharOffset
        )
        _state.value = current.copy(speed = nextSpeed, currentCharOffset = resumeOffset)
        tts?.setSpeechRate(nextSpeed)
        if (current.isPlaying && ttsInitialized) {
            activeUtteranceId = ""
            stopProgressTicker()
            tts?.stop()
            speakCurrentTurnFromOffset(resumeOffset)
        }
    }

    // +10 seconds forward
    fun skipNext() {
        val current = _state.value
        val turn = current.currentTurn ?: return
        if (!current.isActive) return

        val jumpChars = (145f * current.speed).toInt().coerceAtLeast(80)
        val targetOffset = current.currentCharOffset + jumpChars
        activeUtteranceId = ""
        stopProgressTicker()
        tts?.stop()

        if (targetOffset < turn.line.length - 16) {
            val nextStart = snapForwardToWordStart(turn.line, targetOffset)
            if (nextStart < turn.line.length - 8) {
                _state.value = current.copy(currentCharOffset = nextStart, isPlaying = true)
                if (ttsInitialized) speakCurrentTurnFromOffset(nextStart) else pendingAutoPlay = true
                return
            }
        }

        if (current.currentIndex < current.turns.lastIndex) {
            _state.value = current.copy(
                currentIndex = current.currentIndex + 1,
                currentCharOffset = 0,
                isPlaying = true
            )
            if (ttsInitialized) speakCurrentTurnFromOffset(0) else pendingAutoPlay = true
        } else {
            _state.value = current.copy(isPlaying = false, currentIndex = 0, currentCharOffset = 0)
        }
    }

    // -10 seconds rewind
    fun skipPrevious() {
        val current = _state.value
        val turn = current.currentTurn ?: return
        if (!current.isActive) return

        val jumpChars = (145f * current.speed).toInt().coerceAtLeast(80)
        val targetOffset = current.currentCharOffset - jumpChars
        activeUtteranceId = ""
        stopProgressTicker()
        tts?.stop()

        when {
            targetOffset > 12 -> {
                val prevStart = snapToWordStart(turn.line, targetOffset)
                _state.value = current.copy(currentCharOffset = prevStart, isPlaying = true)
                if (ttsInitialized) speakCurrentTurnFromOffset(prevStart) else pendingAutoPlay = true
            }
            current.currentCharOffset > 20 || current.currentIndex == 0 -> {
                _state.value = current.copy(currentCharOffset = 0, isPlaying = true)
                if (ttsInitialized) speakCurrentTurnFromOffset(0) else pendingAutoPlay = true
            }
            else -> {
                _state.value = current.copy(
                    currentIndex = current.currentIndex - 1,
                    currentCharOffset = 0,
                    isPlaying = true
                )
                if (ttsInitialized) speakCurrentTurnFromOffset(0) else pendingAutoPlay = true
            }
        }
    }

    fun stopAndClose() {
        pendingAutoPlay = false
        activeUtteranceId = ""
        stopProgressTicker()
        tts?.stop()
        _state.value = AudioPlaybackState(isReady = ttsInitialized, speed = _state.value.speed)
    }

    fun release() {
        pendingAutoPlay = false
        activeUtteranceId = ""
        stopProgressTicker()
        tts?.stop()
        tts?.shutdown()
        tts = null
        scope.cancel()
    }

    private fun onTurnFinished(utteranceId: String?) {
        val current = _state.value
        if (!current.isPlaying) return
        if (utteranceId == null || utteranceId != activeUtteranceId) return

        stopProgressTicker()
        if (current.currentIndex < current.turns.lastIndex) {
            _state.value = current.copy(
                currentIndex = current.currentIndex + 1,
                currentCharOffset = 0
            )
            speakCurrentTurnFromOffset(0)
        } else {
            _state.value = current.copy(isPlaying = false, currentIndex = 0, currentCharOffset = 0)
        }
    }

    private fun speakCurrentTurnFromOffset(offset: Int) {
        val current = _state.value
        val turn = current.currentTurn ?: return
        val engine = tts ?: return

        val safeOffset = offset.coerceIn(0, (turn.line.length - 1).coerceAtLeast(0))
        val textToSpeak = turn.line.substring(safeOffset).trim()
        if (textToSpeak.isEmpty()) {
            val synthId = "turn_${current.currentIndex}_${++utteranceSequence}"
            activeUtteranceId = synthId
            onTurnFinished(synthId)
            return
        }

        val uid = "turn_${current.currentIndex}_${++utteranceSequence}"
        activeUtteranceId = uid
        engine.setSpeechRate(current.speed)
        engine.setPitch(if (turn.speaker.contains("سائل") || turn.speaker.contains("طالب")) 1.06f else 0.98f)
        engine.speak(textToSpeak, TextToSpeech.QUEUE_FLUSH, null, uid)
        startProgressTicker()
    }

    private fun startProgressTicker() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (isActive) {
                delay(250L)
                val current = _state.value
                if (!current.isPlaying) break
                val lineLen = current.currentTurn?.line?.length ?: continue
                val step = (3.6f * current.speed).toInt().coerceAtLeast(1)
                val nextOffset = (current.currentCharOffset + step).coerceAtMost(lineLen)
                if (nextOffset != current.currentCharOffset) {
                    _state.value = current.copy(currentCharOffset = nextOffset)
                }
            }
        }
    }

    private fun stopProgressTicker() {
        progressJob?.cancel()
        progressJob = null
    }

    private fun snapToWordStart(text: String, offset: Int): Int {
        if (text.isEmpty() || offset <= 0) return 0
        val clamped = offset.coerceIn(0, text.lastIndex)
        if (text[clamped] == ' ') return (clamped + 1).coerceAtMost(text.lastIndex)
        val prevSpace = text.lastIndexOf(' ', startIndex = clamped)
        return if (prevSpace < 0) 0 else (prevSpace + 1).coerceAtMost(text.lastIndex)
    }

    private fun snapForwardToWordStart(text: String, offset: Int): Int {
        if (text.isEmpty() || offset >= text.length) return text.length
        val clamped = offset.coerceIn(0, text.lastIndex)
        if (text[clamped] == ' ') return (clamped + 1).coerceAtMost(text.length)
        val nextSpace = text.indexOf(' ', startIndex = clamped)
        return if (nextSpace < 0) text.length else (nextSpace + 1).coerceAtMost(text.length)
    }
}
