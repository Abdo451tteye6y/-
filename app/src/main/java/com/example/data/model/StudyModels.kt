package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.Exclude
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class LectureSourceType {
    RECORDING,
    AUDIO_FILE,
    TEXT_NOTE;

    companion object {
        fun fromRaw(raw: String): LectureSourceType =
            entries.firstOrNull { it.name == raw } ?: TEXT_NOTE
    }
}

object LectureTranscriptionStatus {
    const val PENDING_TRANSCRIPTION = "PENDING_TRANSCRIPTION"
    const val TRANSCRIBING = "TRANSCRIBING"
    const val FAILED = "FAILED"
    const val COMPLETED = "COMPLETED"
}

enum class SessionType(val labelAr: String) {
    LECTURE("محاضرة"),
    STUDY("مذاكرة"),
    EXAM_PREP("مراجعة اختبار");

    companion object {
        fun fromRaw(raw: String): SessionType =
            entries.firstOrNull { it.name == raw } ?: STUDY
    }
}

@Keep
@IgnoreExtraProperties
data class Folder(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val colorHex: String = "#0D9488",
    val iconName: String = "folder",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Lecture(
    @DocumentId val id: String = "",
    val userId: String = "",
    val folderId: String = "",
    val title: String = "",
    val courseName: String = "",
    val transcript: String = "",
    val summary: String = "",
    val keyPoints: List<String> = emptyList(),
    val sourceType: String = LectureSourceType.TEXT_NOTE.name,
    val durationSeconds: Long = 0L,
    val encrypted: Boolean = false,
    val linkedPdfId: String = "",
    val linkedPdfTitle: String = "",
    val extraCurricularNotes: List<String> = emptyList(),
    val masteryPercent: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
    @get:Exclude val transcriptionStatus: String = LectureTranscriptionStatus.COMPLETED,
    @get:Exclude val localAudioPath: String = "",
    @get:Exclude val transcriptionError: String = ""
)

@Keep
@IgnoreExtraProperties
data class CurriculumPdf(
    @DocumentId val id: String = "",
    val userId: String = "",
    val folderId: String = "",
    val title: String = "",
    val fileName: String = "",
    val summary: String = "",
    val pageCount: Long = 0L,
    val sizeBytes: Long = 0L,
    val localCacheKey: String = "",
    val masteryPercent: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class StudySession(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val courseName: String = "",
    val dayOfWeek: Long = 1L,
    val startTime: String = "09:00",
    val endTime: String = "10:00",
    val sessionType: String = SessionType.STUDY.name,
    val reminderEnabled: Boolean = true,
    val completed: Boolean = false,
    val notes: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class NewsSource(
    @DocumentId val id: String = "",
    val userId: String = "",
    val institutionName: String = "",
    val feedUrl: String = "",
    val alertKeywords: List<String> = emptyList(),
    val alertsEnabled: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class NewsArticle(
    @DocumentId val id: String = "",
    val userId: String = "",
    val sourceId: String = "",
    val institutionName: String = "",
    val title: String = "",
    val summary: String = "",
    val articleUrl: String = "",
    val publishedLabel: String = "",
    val important: Boolean = false,
    val bookmarked: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class UserPreferences(
    @DocumentId val id: String = "settings",
    val userId: String = "",
    val nightReadingMode: Boolean = true,
    val readingFontScale: Double = 1.0,
    val e2eeEnabled: Boolean = false,
    val e2eeSalt: String = "",
    val e2eeVerifier: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class ChatMessage(
    val id: String,
    val isFromUser: Boolean,
    val text: String
)

enum class SearchCategory(val labelAr: String) {
    LECTURE("محاضرة وملخص"),
    PDF("منهج PDF"),
    FOLDER("مجلد"),
    SCHEDULE("جدول المذاكرة"),
    NEWS("أخبار الجامعة")
}

data class SearchHit(
    val id: String,
    val category: SearchCategory,
    val title: String,
    val subtitle: String,
    val snippet: String
)

data class FlashcardItem(
    val id: String,
    val front: String,
    val back: String
)

data class QuizQuestionItem(
    val id: String,
    val question: String,
    val options: List<String>,
    val correctIndex: Int,
    val explanation: String
)

data class LectureReviewState(
    val flashcards: List<FlashcardItem> = emptyList(),
    val quizQuestions: List<QuizQuestionItem> = emptyList(),
    val isGenerating: Boolean = false,
    val error: String? = null
)

data class PodcastTurn(
    val speaker: String,
    val line: String
)

data class MindMapNode(
    val id: String,
    val label: String,
    val level: Int = 1
)

data class MindMapEdge(
    val fromId: String,
    val toId: String
)

data class MindMapGraph(
    val title: String,
    val nodes: List<MindMapNode>,
    val edges: List<MindMapEdge>
)

enum class ExamQuestionType(val labelAr: String) {
    MCQ("اختيار من متعدد"),
    TRUE_FALSE("صح / خطأ");

    companion object {
        fun fromRaw(raw: String): ExamQuestionType =
            if (raw.equals("TRUE_FALSE", ignoreCase = true) || raw.equals("TF", ignoreCase = true)) {
                TRUE_FALSE
            } else {
                MCQ
            }
    }
}

data class ExamQuestionItem(
    val id: String,
    val type: ExamQuestionType,
    val question: String,
    val options: List<String>,
    val correctIndex: Int,
    val explanation: String,
    val topicTag: String
)

data class StudyAssistState(
    val isGeneratingAudio: Boolean = false,
    val isGeneratingMindMap: Boolean = false,
    val isGeneratingExam: Boolean = false,
    val isComparingPdf: Boolean = false,
    val podcastTurns: List<PodcastTurn> = emptyList(),
    val mindMap: MindMapGraph? = null,
    val examQuestions: List<ExamQuestionItem> = emptyList(),
    val error: String? = null,
    val comparisonError: String? = null
)

enum class ReviewTargetType {
    LECTURE,
    PDF
}

data class SpacedReviewCandidate(
    val id: String,
    val type: ReviewTargetType,
    val title: String,
    val summary: String,
    val contentText: String,
    val localCacheKey: String = "",
    val masteryPercent: Long,
    val createdAtMillis: Long
)

data class RapidReviewItem(
    val id: String,
    val cueFront: String,
    val cueBack: String,
    val question: String,
    val options: List<String>,
    val correctIndex: Int,
    val explanation: String
)

data class RapidReviewOverlayState(
    val isVisible: Boolean = false,
    val candidate: SpacedReviewCandidate? = null,
    val items: List<RapidReviewItem> = emptyList(),
    val isLoading: Boolean = false,
    val error: String? = null
)

enum class AssistantActionType(val defaultButtonLabel: String) {
    STUDY_PLANNER("فتح الجدول الدراسي"),
    CAMPUS_NEWS("فتح أخبار الجامعة"),
    LECTURES("فتح المحاضرات"),
    PDFS("فتح المناهج")
}

data class AssistantAction(
    val type: AssistantActionType,
    val summary: String,
    val buttonLabel: String = type.defaultButtonLabel
)

data class AssistantChatMessage(
    val id: String,
    val isFromUser: Boolean,
    val text: String,
    val attachmentLabel: String? = null,
    val actions: List<AssistantAction> = emptyList()
)

data class ParsedSessionNotes(
    val room: String,
    val lecturer: String,
    val extraNotes: String
)

fun formatSessionNotes(room: String, lecturer: String, extraNotes: String): String {
    val cleanRoom = room.trim()
    val cleanLecturer = lecturer.trim()
    val cleanExtra = extraNotes.trim()
    val metaParts = buildList {
        if (cleanRoom.isNotEmpty()) add("القاعة: $cleanRoom")
        if (cleanLecturer.isNotEmpty()) add("المحاضر: $cleanLecturer")
    }
    val meta = metaParts.joinToString(" • ")
    return when {
        meta.isNotEmpty() && cleanExtra.isNotEmpty() -> "$meta\n$cleanExtra"
        meta.isNotEmpty() -> meta
        else -> cleanExtra
    }.take(500)
}

fun parseSessionNotes(rawNotes: String): ParsedSessionNotes {
    var room = ""
    var lecturer = ""
    val extraLines = mutableListOf<String>()
    rawNotes.lines().forEach { line ->
        val trimmed = line.trim()
        if (trimmed.isEmpty()) return@forEach
        val segments = trimmed.split(" • ")
        val remainingSegments = mutableListOf<String>()
        segments.forEach { seg ->
            val s = seg.trim()
            when {
                s.startsWith("القاعة:") -> room = s.removePrefix("القاعة:").trim()
                s.startsWith("المحاضر:") -> lecturer = s.removePrefix("المحاضر:").trim()
                else -> remainingSegments.add(s)
            }
        }
        if (remainingSegments.isNotEmpty()) {
            extraLines.add(remainingSegments.joinToString(" • "))
        }
    }
    return ParsedSessionNotes(
        room = room,
        lecturer = lecturer,
        extraNotes = extraLines.joinToString("\n")
    )
}
