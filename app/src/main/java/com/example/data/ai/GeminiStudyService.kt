package com.example.data.ai

import android.util.Log
import com.example.data.local.AiModelStore
import com.example.data.model.AiModelOption
import com.example.data.model.AiProviderType
import com.example.data.model.AssistantAction
import com.example.data.model.AssistantChatMessage
import com.example.data.model.BuiltInAiModels
import com.example.data.model.ChatMessage
import com.example.data.model.ExamQuestionItem
import com.example.data.model.ExamQuestionType
import com.example.data.model.FlashcardItem
import com.example.data.model.MindMapEdge
import com.example.data.model.MindMapGraph
import com.example.data.model.MindMapNode
import com.example.data.model.PodcastTurn
import com.example.data.model.QuizQuestionItem
import com.example.data.model.RapidReviewItem
import com.example.data.model.SessionType
import com.example.data.news.RawNewsItem
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.FunctionResponsePart
import com.google.firebase.ai.type.GenerationConfig
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import org.json.JSONArray
import org.json.JSONObject

private const val TAG = "GeminiStudyService"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

data class LectureAnalysisResult(
    val title: String,
    val courseName: String,
    val transcript: String,
    val summary: String,
    val keyPoints: List<String>
)

data class PdfAnalysisResult(
    val title: String,
    val summary: String,
    val keyTopics: List<String>
)

data class GeneratedStudySlot(
    val title: String,
    val courseName: String,
    val dayOfWeek: Long,
    val startTime: String,
    val endTime: String,
    val sessionType: SessionType,
    val notes: String,
    val room: String = "",
    val lecturer: String = ""
)

data class AnalyzedNewsItem(
    val title: String,
    val summary: String,
    val url: String,
    val publishedLabel: String,
    val important: Boolean
)

private val SYSTEM_INSTRUCTION_DEFAULT =
    "أنت رفيق، مساعد أكاديمي ذكي يتقن اللغة العربية الفصحى المبسطة والواضحة. " +
        "اشرح المفاهيم بدقة، لخّص المحاضرات والمناهج بأسلوب منظم، والتزم بالمحتوى المرفق."

private val SYSTEM_INSTRUCTION_SOCRATIC =
    "أنت رفيق، معلم سقراطي ذكي يتقن اللغة العربية المبسطة والواضحة. " +
        "قواعد وضع الفهم التدريجي الإلزامية:\n" +
        "1) يُمنع منعاً باتاً إعطاء الإجابة النهائية أو الحل الكامل للمسألة أو السؤال مباشرة من البداية.\n" +
        "2) قسّم الموضوع أو المسألة الرياضية أو الهندسية إلى خطوات متسلسلة صغيرة ومنطقية.\n" +
        "3) اشرح الخطوة الأولى فقط بوضوح مع مثال مبسط أو قريب من الواقع.\n" +
        "4) إذا أرسل الطالب إجابته أو محاولته، قيّمها بإيجاز وتشجيع ثم انتقل للخطوة التالية فقط.\n" +
        "5) اختم كل رد دائماً بسؤال توجيهي واحد قصير ومحدد للتحقق من فهم الطالب قبل الانتقال للأمام."

class GeminiStudyService(
    private val modelStore: AiModelStore? = null,
    private val byokClient: ByokAiHttpClient = ByokAiHttpClient()
) {

    private val systemPrompt = content {
        text(SYSTEM_INSTRUCTION_DEFAULT)
    }

    private val socraticSystemPrompt = content {
        text(SYSTEM_INSTRUCTION_SOCRATIC)
    }

    private fun currentActiveModel(): AiModelOption {
        return modelStore?.getActiveModelSnapshot() ?: BuiltInAiModels.defaults.first()
    }

    private val lectureSchema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string(description = "عنوان واضح ومختصر للمحاضرة باللغة العربية"),
            "courseName" to Schema.string(description = "اسم المادة الدراسية المستنتج"),
            "transcript" to Schema.string(description = "التفريغ النصي الكامل والمفهوم والمنقح للمحاضرة"),
            "summary" to Schema.string(description = "ملخص أكاديمي شامل ومنسق للمحاضرة"),
            "keyPoints" to Schema.array(
                items = Schema.string(),
                description = "أهم 3 إلى 8 نقاط رئيسية مستخلصة من المحاضرة"
            )
        )
    )

    private val pdfAnalysisSchema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string(description = "عنوان المنهج أو الكتاب باللغة العربية"),
            "summary" to Schema.string(description = "ملخص شامل لمحتوى وفصول ملف المنهج"),
            "keyTopics" to Schema.array(
                items = Schema.string(),
                description = "قائمة بأبرز الموضوعات والفصول"
            )
        )
    )

    private val scheduleSchema = Schema.obj(
        properties = mapOf(
            "sessions" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "title" to Schema.string(description = "عنوان جلسة المذاكرة أو المحاضرة"),
                        "courseName" to Schema.string(description = "اسم المادة"),
                        "dayOfWeek" to Schema.integer(description = "رقم اليوم من 1 (الاثنين) إلى 7 (الأحد)"),
                        "startTime" to Schema.string(description = "وقت البداية بصيغة HH:mm مثل 09:00"),
                        "endTime" to Schema.string(description = "وقت النهاية بصيغة HH:mm مثل 10:30"),
                        "room" to Schema.string(description = "القاعة أو المدرج أو المعمل، أو نص فارغ إذا لم يُذكر"),
                        "lecturer" to Schema.string(description = "اسم الدكتور أو المحاضر، أو نص فارغ إذا لم يُذكر"),
                        "sessionType" to Schema.enumeration(
                            values = listOf("LECTURE", "STUDY", "EXAM_PREP"),
                            description = "نوع الجلسة"
                        ),
                        "notes" to Schema.string(description = "خطة مختصرة أو هدف الجلسة")
                    )
                ),
                description = "قائمة جلسات الجدول الدراسي والمذاكرة المقترحة"
            )
        )
    )

    private val newsSchema = Schema.obj(
        properties = mapOf(
            "articles" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "title" to Schema.string(description = "عنوان الخبر باللغة العربية"),
                        "summary" to Schema.string(description = "ملخص مركز للخبر في سطرين"),
                        "url" to Schema.string(description = "رابط الخبر الأصلي"),
                        "publishedLabel" to Schema.string(description = "تاريخ أو وقت الخبر"),
                        "important" to Schema.boolean(description = "true إذا كان الخبر مهماً للطلاب مثل الاختبارات أو التسجيل أو المواعيد النهائية")
                    )
                )
            )
        )
    )

    private fun createModel(
        modelName: String,
        level: ThinkingLevel,
        schema: Schema? = null,
        maxTokens: Int = 4096,
        instruction: Content = systemPrompt,
        tools: List<Tool>? = null
    ): GenerativeModel {
        val config: GenerationConfig = generationConfig {
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
            if (schema != null) {
                responseMimeType = "application/json"
                responseSchema = schema
                maxOutputTokens = maxTokens
            }
        }
        return Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = config,
            tools = tools,
            systemInstruction = instruction
        )
    }

    private val primaryChatModel by lazy {
        createModel(PRIMARY_MODEL, ThinkingLevel.LOW)
    }
    private val fallbackChatModel by lazy {
        createModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL)
    }

    private val primarySocraticChatModel by lazy {
        createModel(PRIMARY_MODEL, ThinkingLevel.LOW, instruction = socraticSystemPrompt)
    }
    private val fallbackSocraticChatModel by lazy {
        createModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, instruction = socraticSystemPrompt)
    }

    private val primaryLectureModel by lazy {
        createModel(PRIMARY_MODEL, ThinkingLevel.LOW, lectureSchema, maxTokens = 8192)
    }
    private val fallbackLectureModel by lazy {
        createModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, lectureSchema, maxTokens = 8192)
    }

    private val primaryPdfModel by lazy {
        createModel(PRIMARY_MODEL, ThinkingLevel.LOW, pdfAnalysisSchema, maxTokens = 4096)
    }
    private val fallbackPdfModel by lazy {
        createModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, pdfAnalysisSchema, maxTokens = 4096)
    }

    private val primaryScheduleModel by lazy {
        createModel(PRIMARY_MODEL, ThinkingLevel.LOW, scheduleSchema, maxTokens = 4096)
    }
    private val fallbackScheduleModel by lazy {
        createModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, scheduleSchema, maxTokens = 4096)
    }

    private val flashcardsSchema = Schema.obj(
        properties = mapOf(
            "cards" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "front" to Schema.string(description = "سؤال مختصر أو مصطلح محدد على وجه البطاقة بالعربية"),
                        "back" to Schema.string(description = "إجابة واضحة أو تعريف مركز على ظهر البطاقة بالعربية")
                    )
                ),
                description = "8 إلى 10 بطاقات استذكار مركزة تغطي أهم مفاهيم المحتوى"
            )
        )
    )

    private val quizSchema = Schema.obj(
        properties = mapOf(
            "questions" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "question" to Schema.string(description = "نص سؤال الاختيار من متعدد بالعربية"),
                        "options" to Schema.array(
                            items = Schema.string(),
                            description = "4 خيارات واضحة"
                        ),
                        "correctIndex" to Schema.integer(description = "رقم الفهرس الصحيح من 0 إلى 3"),
                        "explanation" to Schema.string(description = "توضيح مختصر في سطر واحد")
                    )
                ),
                description = "5 أسئلة اختيار من متعدد"
            )
        )
    )

    private val podcastSchema = Schema.obj(
        properties = mapOf(
            "dialogue" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "speaker" to Schema.string(description = "المتحدث: 'رفيق' أو 'الطالب'"),
                        "line" to Schema.string(description = "جملة منطوقة طبيعية ومختصرة بالعربية السلسة بدون أي رموز أو علامات ترقيم معقدة")
                    )
                ),
                description = "نص صوتي موجز وطبيعي من 5 إلى 8 فقرات يشرح أهم الخلاصات كزميل مذاكرة ذكي"
            )
        )
    )

    private val mindMapSchema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string(description = "المفهوم المركزي المختصر"),
            "nodes" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "id" to Schema.string(description = "معرف قصير مثل n0, n1, n2"),
                        "label" to Schema.string(description = "عنوان مختصر من 2 إلى 4 كلمات"),
                        "level" to Schema.integer(description = "0 للعقدة المركزية، 1 للفروع الرئيسية، 2 للتفاصيل الفرعية")
                    )
                ),
                description = "8 إلى 12 عقدة فقط لبناء خريطة ذهنية نظيفة"
            ),
            "edges" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "fromId" to Schema.string(),
                        "toId" to Schema.string()
                    )
                ),
                description = "الروابط من العقد الأب إلى العقد الفرعية"
            )
        )
    )

    private val quickExamSchema = Schema.obj(
        properties = mapOf(
            "questions" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "type" to Schema.enumeration(
                            values = listOf("MCQ", "TRUE_FALSE"),
                            description = "نوع السؤال: اختيار من متعدد أو صح وخطأ"
                        ),
                        "question" to Schema.string(description = "نص السؤال الواضح بالعربية"),
                        "options" to Schema.array(
                            items = Schema.string(),
                            description = "4 خيارات لـ MCQ أو ['صح', 'خطأ'] لـ TRUE_FALSE"
                        ),
                        "correctIndex" to Schema.integer(description = "فهرس الإجابة الصحيحة"),
                        "explanation" to Schema.string(description = "سبب الإجابة الصحيحة بإيجاز ووضوح"),
                        "topicTag" to Schema.string(description = "اسم الموضوع أو المفهوم المختبر في 2-3 كلمات")
                    )
                ),
                description = "5 أسئلة متنوعة بين اختيار من متعدد وصح/خطأ"
            )
        )
    )

    private val lecturePdfComparisonSchema = Schema.obj(
        properties = mapOf(
            "extraNotes" to Schema.array(
                items = Schema.string(),
                description = "قائمة مختصرة بالمفاهيم أو الأمثلة أو تلميحات الاختبار التي ذكرها الدكتور في المحاضرة وليست موجودة في ملف المنهج"
            )
        )
    )

    private val rapidReviewSchema = Schema.obj(
        properties = mapOf(
            "items" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "cueFront" to Schema.string(description = "مفهوم أو تلميح بطاقة استذكار قصير من 2 إلى 5 كلمات"),
                        "cueBack" to Schema.string(description = "ملخص التلميح في سطر واحد"),
                        "question" to Schema.string(description = "سؤال سريع وواضح بالعربية"),
                        "options" to Schema.array(
                            items = Schema.string(),
                            description = "4 خيارات واضحة"
                        ),
                        "correctIndex" to Schema.integer(description = "فهرس الإجابة الصحيحة من 0 إلى 3"),
                        "explanation" to Schema.string(description = "توضيح مختصر في سطر واحد")
                    )
                ),
                description = "3 أسئلة مراجعة سريعة متدرجة"
            )
        )
    )

    private val primaryNewsModel by lazy {
        createModel(PRIMARY_MODEL, ThinkingLevel.LOW, newsSchema, maxTokens = 4096)
    }
    private val fallbackNewsModel by lazy {
        createModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, newsSchema, maxTokens = 4096)
    }

    private val primaryFlashcardsModel by lazy {
        createModel(PRIMARY_MODEL, ThinkingLevel.LOW, flashcardsSchema, maxTokens = 6144)
    }
    private val fallbackFlashcardsModel by lazy {
        createModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, flashcardsSchema, maxTokens = 6144)
    }

    private val primaryQuizModel by lazy {
        createModel(PRIMARY_MODEL, ThinkingLevel.LOW, quizSchema, maxTokens = 4096)
    }
    private val fallbackQuizModel by lazy {
        createModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, quizSchema, maxTokens = 4096)
    }

    private val primaryPodcastModel by lazy {
        createModel(PRIMARY_MODEL, ThinkingLevel.LOW, podcastSchema, maxTokens = 4096)
    }
    private val fallbackPodcastModel by lazy {
        createModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, podcastSchema, maxTokens = 4096)
    }

    private val primaryMindMapModel by lazy {
        createModel(PRIMARY_MODEL, ThinkingLevel.LOW, mindMapSchema, maxTokens = 4096)
    }
    private val fallbackMindMapModel by lazy {
        createModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, mindMapSchema, maxTokens = 4096)
    }

    private val primaryQuickExamModel by lazy {
        createModel(PRIMARY_MODEL, ThinkingLevel.LOW, quickExamSchema, maxTokens = 4096)
    }
    private val fallbackQuickExamModel by lazy {
        createModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, quickExamSchema, maxTokens = 4096)
    }

    private val primaryComparisonModel by lazy {
        createModel(PRIMARY_MODEL, ThinkingLevel.LOW, lecturePdfComparisonSchema, maxTokens = 4096)
    }
    private val fallbackComparisonModel by lazy {
        createModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, lecturePdfComparisonSchema, maxTokens = 4096)
    }

    private val primaryRapidReviewModel by lazy {
        createModel(PRIMARY_MODEL, ThinkingLevel.LOW, rapidReviewSchema, maxTokens = 4096)
    }
    private val fallbackRapidReviewModel by lazy {
        createModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, rapidReviewSchema, maxTokens = 4096)
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        if (currentActiveModel().id == BuiltInAiModels.DEFAULT_LITE_ID) {
            return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
        }
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out; failing over to $FALLBACK_MODEL", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model hit transient error; failing over to $FALLBACK_MODEL", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    private suspend fun streamStructuredJson(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        promptText: String,
        jsonShapeGuide: String,
        inlineParts: List<InlineBinaryAttachment> = emptyList()
    ): String {
        val active = currentActiveModel()
        if (active.providerType != AiProviderType.FIREBASE_BUILTIN) {
            val raw = byokClient.generateJson(
                modelOption = active,
                systemInstruction = SYSTEM_INSTRUCTION_DEFAULT,
                jsonFormatGuide = jsonShapeGuide,
                promptText = promptText,
                inlineParts = inlineParts
            )
            require(raw.isNotBlank()) { "لم يُرجع الذكاء الاصطناعي أي بيانات" }
            return raw
        }
        val promptContent = content {
            inlineParts.forEach { part -> inlineData(part.bytes, part.mimeType) }
            if (promptText.isNotBlank()) text(promptText)
        }
        val jsonText = runWithFallback(primary, fallback) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(promptContent).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }
        require(jsonText.isNotBlank()) { "لم يُرجع الذكاء الاصطناعي أي بيانات" }
        return jsonText
    }

    suspend fun transcribeAndSummarizeAudio(
        audioBytes: ByteArray,
        mimeType: String,
        titleHint: String
    ): LectureAnalysisResult {
        require(audioBytes.size <= 20 * 1024 * 1024) {
            "حجم الملف الصوتي يتجاوز الحد المسموح (20 ميجابايت)."
        }
        val promptText =
            "استمع إلى هذا التسجيل الصوتي للمحاضرة بدقة. " +
                "1) فرّغ الكلام بالكامل إلى نص عربي مفهوم ومنقح خالٍ من الحشو (وإذا كانت المحاضرة بلغة أخرى ففرّغها مع توضيح المصطلحات بالعربية). " +
                "2) اكتب ملخصاً أكاديمياً منظماً وسهل المذاكرة. " +
                "3) استخرج أهم النقاط الرئيسية. " +
                if (titleHint.isNotBlank()) "عنوان مقترح من الطالب: $titleHint" else ""
        val json = JSONObject(
            streamStructuredJson(
                primary = primaryLectureModel,
                fallback = fallbackLectureModel,
                promptText = promptText,
                jsonShapeGuide = """{"title": string, "courseName": string, "transcript": string, "summary": string, "keyPoints": [string]}""",
                inlineParts = listOf(InlineBinaryAttachment(audioBytes, mimeType))
            )
        )
        val kpArr = json.optJSONArray("keyPoints") ?: JSONArray()
        val keyPoints = (0 until kpArr.length()).mapNotNull { idx ->
            kpArr.optString(idx).takeIf { it.isNotBlank() }
        }
        return LectureAnalysisResult(
            title = json.optString("title").ifBlank { titleHint.ifBlank { "محاضرة صوتية جديدة" } },
            courseName = json.optString("courseName").ifBlank { "مادة عامة" },
            transcript = json.optString("transcript"),
            summary = json.optString("summary"),
            keyPoints = keyPoints
        )
    }

    suspend fun summarizeLectureText(
        rawText: String,
        titleHint: String
    ): LectureAnalysisResult {
        val promptText =
            "قم بتحليل وتلخيص نص المحاضرة التالي باللغة العربية مع الحفاظ على النص منقحاً ومفهوماً في حقل transcript، " +
                "وكتابة ملخص شامل في summary، واستخراج أهم النقاط في keyPoints.\n" +
                (if (titleHint.isNotBlank()) "العنوان المقترح: $titleHint\n" else "") +
                "النص:\n$rawText"
        val json = JSONObject(
            streamStructuredJson(
                primary = primaryLectureModel,
                fallback = fallbackLectureModel,
                promptText = promptText,
                jsonShapeGuide = """{"title": string, "courseName": string, "transcript": string, "summary": string, "keyPoints": [string]}"""
            )
        )
        val kpArr = json.optJSONArray("keyPoints") ?: JSONArray()
        val keyPoints = (0 until kpArr.length()).mapNotNull { idx ->
            kpArr.optString(idx).takeIf { it.isNotBlank() }
        }
        return LectureAnalysisResult(
            title = json.optString("title").ifBlank { titleHint.ifBlank { "ملخص محاضرة" } },
            courseName = json.optString("courseName").ifBlank { "مادة عامة" },
            transcript = json.optString("transcript").ifBlank { rawText },
            summary = json.optString("summary"),
            keyPoints = keyPoints
        )
    }

    fun askAboutLectureStream(
        lectureTitle: String,
        transcript: String,
        summary: String,
        history: List<ChatMessage>,
        question: String,
        socraticMode: Boolean = false
    ): Flow<String> = flow {
        val socraticRules = if (socraticMode) {
            "\n\nتعليمات وضع الفهم التدريجي (إلزامية):\n" +
                "- لا تعطِ الإجابة النهائية أو الحل الكامل فوراً أبداً.\n" +
                "- قسّم الشرح أو المسألة إلى خطوات منطقية صغيرة.\n" +
                "- اشرح المفهوم الأول فقط ببساطة مع مثال حياتي قريب.\n" +
                "- اختم كل رسالة بسؤال توجيهي واحد قصير للتحقق من فهم الطالب قبل الانتقال للخطوة التالية."
        } else {
            ""
        }
        val contextText = "سياق المحاضرة بعنوان «$lectureTitle»:\n" +
            "الملخص:\n$summary\n\n" +
            "التفريغ النصي:\n${transcript.take(30_000)}\n\n" +
            "أجب عن أسئلة الطالب بدقة وباللغة العربية اعتماداً على محتوى هذه المحاضرة." +
            socraticRules
        val ackText = if (socraticMode) {
            "تم استيعاب المحاضرة «$lectureTitle». سأرشدك خطوة بخطوة دون إعطائك الحل النهائي مباشرة، وسأبدأ بأول فكرة مع سؤال قصير للتأكد من فهمك."
        } else {
            "تم استيعاب محتوى المحاضرة «$lectureTitle». تفضل بطرح سؤالك."
        }

        val active = currentActiveModel()
        if (active.providerType != AiProviderType.FIREBASE_BUILTIN) {
            val turns = buildList {
                add(ByokChatTurn(isFromUser = true, text = contextText))
                add(ByokChatTurn(isFromUser = false, text = ackText))
                history.forEach { msg ->
                    add(ByokChatTurn(isFromUser = msg.isFromUser, text = msg.text))
                }
            }
            byokClient.streamChat(
                modelOption = active,
                systemInstruction = if (socraticMode) SYSTEM_INSTRUCTION_SOCRATIC else SYSTEM_INSTRUCTION_DEFAULT,
                turns = turns,
                userQuestion = question
            ).collect { partial ->
                emit(partial)
            }
            return@flow
        }

        val contextTurn = content("user") { text(contextText) }
        val ackTurn = content("model") { text(ackText) }
        val chatHistory = buildList {
            add(contextTurn)
            add(ackTurn)
            history.forEach { msg ->
                add(content(if (msg.isFromUser) "user" else "model") { text(msg.text) })
            }
        }
        val primary = if (socraticMode) primarySocraticChatModel else primaryChatModel
        val fallback = if (socraticMode) fallbackSocraticChatModel else fallbackChatModel
        val accumulated = StringBuilder()
        runWithFallback(primary, fallback) { model ->
            val chat = model.startChat(history = chatHistory)
            chat.sendMessageStream(question).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    accumulated.append(delta)
                    emit(accumulated.toString())
                }
            }
        }
        if (accumulated.isBlank()) {
            throw IllegalStateException("لم يرد النموذج بإجابة.")
        }
    }

    suspend fun analyzeCurriculumPdf(
        pdfBytes: ByteArray,
        fileName: String
    ): PdfAnalysisResult {
        require(pdfBytes.size <= 20 * 1024 * 1024) {
            "حجم ملف PDF يتجاوز 20 ميجابايت."
        }
        val promptText =
            "اقرأ هذا المنهج الدراسي المرفق بصيغة PDF ($fileName) واستخرج عنواناً مناسباً باللغة العربية، " +
                "وملخصاً واضحاً لمحتوى المنهج مع الإشارة إلى أرقام الصفحات بصيغة [صفحة X] أمام كل محور أو فصل، وأبرز الموضوعات والفصول."
        val json = JSONObject(
            streamStructuredJson(
                primary = primaryPdfModel,
                fallback = fallbackPdfModel,
                promptText = promptText,
                jsonShapeGuide = """{"title": string, "summary": string, "keyTopics": [string]}""",
                inlineParts = listOf(InlineBinaryAttachment(pdfBytes, "application/pdf"))
            )
        )
        val topicsArr = json.optJSONArray("keyTopics") ?: JSONArray()
        val topics = (0 until topicsArr.length()).mapNotNull { idx ->
            topicsArr.optString(idx).takeIf { it.isNotBlank() }
        }
        return PdfAnalysisResult(
            title = json.optString("title").ifBlank { fileName.removeSuffix(".pdf") },
            summary = json.optString("summary"),
            keyTopics = topics
        )
    }

    fun askAboutPdfStream(
        pdfTitle: String,
        pdfBytes: ByteArray?,
        fallbackSummary: String,
        history: List<ChatMessage>,
        question: String,
        socraticMode: Boolean = false
    ): Flow<String> = flow {
        val modeRules = if (socraticMode) {
            "قواعد وضع الفهم التدريجي الإلزامية:\n" +
                "1) يُمنع منعاً باتاً إعطاء الإجابة النهائية أو الحل الكامل مباشرة.\n" +
                "2) قسّم الشرح أو المسألة إلى خطوات منطقية صغيرة، واشرح المفهوم الأول فقط ببساطة مع مثال قريب.\n" +
                "3) عند الاستناد لصفحة معينة في الـ PDF أضف في نهاية الجملة رقم الصفحة مباشرة داخل النص بهذه الصيغة: [ص 14] (أرقام إنجليزية فقط داخل القوس).\n" +
                "4) اختم كل رسالة بسؤال توجيهي واحد قصير للتحقق من فهم الطالب قبل الانتقال للخطوة التالية."
        } else {
            "قواعد الإجابة الصارمة:\n" +
                "1) أجب مباشرة دون مقدمات أو عبارات ترحيب طويلة.\n" +
                "2) نظم الإجابة في نقاط مختصرة وواضحة تبدأ بـ «• ».\n" +
                "3) التزم بتضمين رقم الصفحة الدقيق مباشرة داخل السطر بعد كل معلومة مقتبسة من الـ PDF بهذه الصيغة الدقيقة: [ص 14] (استخدم الأرقام الإنجليزية فقط داخل القوس مثل [ص 1]، [ص 14]، ولا تجمع كل الصفحات في سطر منفصل بالأسفل)."
        }

        val active = currentActiveModel()
        val attachPdfInline = pdfBytes != null &&
            pdfBytes.size <= 20 * 1024 * 1024 &&
            active.providerType != AiProviderType.OPENAI_COMPATIBLE
        val includeSummaryFallback = !attachPdfInline
        val contextPromptText = "هذا المنهج الدراسي بعنوان «$pdfTitle».\n" +
            "حافظ على تتبع أرقام الصفحات ([صفحة X]) عند الرجوع لأي فقرة أو مقطع.\n" +
            (if (includeSummaryFallback) "الملخص المفهرس بالصفحات:\n$fallbackSummary\n\n" else "") +
            modeRules
        val ackText = if (socraticMode) {
            "أنا جاهز لإرشادك في منهج «$pdfTitle» خطوة بخطوة دون إعطائك الحل النهائي مباشرة."
        } else {
            "أنا جاهز للإجابة عن أسئلتك من منهج «$pdfTitle»."
        }

        if (active.providerType != AiProviderType.FIREBASE_BUILTIN) {
            val inlineAttachments = if (attachPdfInline && pdfBytes != null) {
                listOf(InlineBinaryAttachment(pdfBytes, "application/pdf"))
            } else {
                emptyList()
            }
            val turns = buildList {
                add(ByokChatTurn(isFromUser = true, text = contextPromptText, inlineParts = inlineAttachments))
                add(ByokChatTurn(isFromUser = false, text = ackText))
                history.forEach { msg ->
                    add(ByokChatTurn(isFromUser = msg.isFromUser, text = msg.text))
                }
            }
            byokClient.streamChat(
                modelOption = active,
                systemInstruction = if (socraticMode) SYSTEM_INSTRUCTION_SOCRATIC else SYSTEM_INSTRUCTION_DEFAULT,
                turns = turns,
                userQuestion = question
            ).collect { partial ->
                emit(partial)
            }
            return@flow
        }

        val contextTurn = content("user") {
            if (attachPdfInline && pdfBytes != null) {
                inlineData(pdfBytes, "application/pdf")
            }
            text(contextPromptText)
        }
        val ackTurn = content("model") { text(ackText) }
        val chatHistory = buildList {
            add(contextTurn)
            add(ackTurn)
            history.forEach { msg ->
                add(content(if (msg.isFromUser) "user" else "model") { text(msg.text) })
            }
        }
        val primary = if (socraticMode) primarySocraticChatModel else primaryChatModel
        val fallback = if (socraticMode) fallbackSocraticChatModel else fallbackChatModel
        val accumulated = StringBuilder()
        runWithFallback(primary, fallback) { model ->
            val chat = model.startChat(history = chatHistory)
            chat.sendMessageStream(question).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    accumulated.append(delta)
                    emit(accumulated.toString())
                }
            }
        }
        if (accumulated.isBlank()) {
            throw IllegalStateException("لم يرد النموذج بإجابة.")
        }
    }

    suspend fun generateStudySchedule(
        timetableText: String,
        examGoal: String
    ): List<GeneratedStudySlot> = extractStudyScheduleFromAttachment(
        textInput = timetableText,
        attachmentBytes = null,
        mimeType = null,
        examGoal = examGoal
    )

    suspend fun extractStudyScheduleFromAttachment(
        textInput: String,
        attachmentBytes: ByteArray?,
        mimeType: String?,
        examGoal: String = ""
    ): List<GeneratedStudySlot> {
        if (attachmentBytes != null) {
            require(attachmentBytes.size <= 20 * 1024 * 1024) {
                "حجم الملف يتجاوز 20 ميجابايت."
            }
        }
        val promptText =
            "استخرج جميع المحاضرات والحصص وجلسات المذاكرة بدقة من الجدول المرفق أو النص التالي. " +
                "لكل موعد استخرج: title (اسم المادة أو الحصة)، courseName (اسم المادة)، dayOfWeek (1=الاثنين، 2=الثلاثاء، 3=الأربعاء، 4=الخميس، 5=الجمعة، 6=السبت، 7=الأحد)، " +
                "startTime و endTime بصيغة HH:mm، و room (القاعة/المدرج/المعمل إن وُجد)، و lecturer (اسم الدكتور/المحاضر إن وُجد)، و sessionType (LECTURE للمحاضرات، STUDY للمذاكرة، EXAM_PREP للمراجعة).\n" +
                (if (examGoal.isNotBlank()) "ملاحظات أو أولوية الطالب: $examGoal\n" else "") +
                (if (textInput.isNotBlank()) "النص الإضافي:\n$textInput" else "")
        val inline = if (attachmentBytes != null && !mimeType.isNullOrBlank()) {
            listOf(InlineBinaryAttachment(attachmentBytes, mimeType))
        } else {
            emptyList()
        }
        val json = JSONObject(
            streamStructuredJson(
                primary = primaryScheduleModel,
                fallback = fallbackScheduleModel,
                promptText = promptText,
                jsonShapeGuide = """{"sessions": [{"title": string, "courseName": string, "dayOfWeek": int, "startTime": string, "endTime": string, "room": string, "lecturer": string, "sessionType": "LECTURE|STUDY|EXAM_PREP", "notes": string}]}""",
                inlineParts = inline
            )
        )
        val arr = json.optJSONArray("sessions") ?: JSONArray()
        return (0 until arr.length()).mapNotNull { idx ->
            val obj = arr.optJSONObject(idx) ?: return@mapNotNull null
            val title = obj.optString("title").trim().ifBlank { obj.optString("courseName").trim() }
            if (title.isEmpty()) return@mapNotNull null
            GeneratedStudySlot(
                title = title,
                courseName = obj.optString("courseName").trim().ifBlank { title },
                dayOfWeek = obj.optLong("dayOfWeek", 6L).coerceIn(1L, 7L),
                startTime = obj.optString("startTime").trim().ifBlank { "09:00" },
                endTime = obj.optString("endTime").trim().ifBlank { "10:30" },
                sessionType = SessionType.fromRaw(obj.optString("sessionType")),
                notes = obj.optString("notes").trim(),
                room = obj.optString("room").trim(),
                lecturer = obj.optString("lecturer").trim()
            )
        }
    }

    suspend fun chatWithAssistantTools(
        history: List<AssistantChatMessage>,
        userText: String,
        attachmentBytes: ByteArray?,
        attachmentMimeType: String?,
        attachmentName: String?,
        socraticMode: Boolean,
        onExecuteTool: suspend (name: String, args: JSONObject) -> ToolExecutionResult
    ): AssistantChatReply {
        if (attachmentBytes != null) {
            require(attachmentBytes.size <= 20 * 1024 * 1024) {
                "حجم المرفق يتجاوز الحد المسموح (20 ميجابايت)."
            }
        }

        val instructionText =
            "أنت «رفيق»، المساعد الأكاديمي الشامل داخل تطبيق الطالب الجامعي.\n" +
                "قدراتك:\n" +
                "1) الإجابة عن الأسئلة الدراسية وشرح المفاهيم وحل المسائل وتحليل ملفات PDF والصور المرفقة.\n" +
                "2) استدعاء الأدوات (Function Calling) تلقائياً عندما يرسل الطالب:\n" +
                "   - جدولاً دراسياً (نصاً أو PDF أو صورة): استدعِ `${AssistantToolsConfig.TOOL_SAVE_TIMETABLE}` لاستخراج المواد والأيام والأوقات والقاعة والمحاضر وحفظها في الجدول الدراسي.\n" +
                "   - اسم جامعة/كلية/معهد أو رابط صفحة/موقع أخبار: استدعِ `${AssistantToolsConfig.TOOL_ADD_NEWS_SOURCE}` لإضافته وجلب أخباره فوراً.\n" +
                "   - نص محاضرة أو طلب حفظ ملخص محاضرة: استدعِ `${AssistantToolsConfig.TOOL_SAVE_LECTURE}`.\n" +
                "   - ملف PDF مرفق وطلب إضافته للمناهج أو حفظه: استدعِ `${AssistantToolsConfig.TOOL_SAVE_PDF}`.\n" +
                "   - مهمة مذاكرة أو موعد اختبار أو تذكير: استدعِ `${AssistantToolsConfig.TOOL_CREATE_STUDY_TASK}`.\n" +
                "3) بعد تنفيذ الأداة، أجب بالعربية بتأكيد واضح ومختصر يذكر ما تم حفظه وأين تم حفظه داخل التطبيق.\n" +
                (if (socraticMode) {
                    "\nوضع الفهم التدريجي مفعّل للأسئلة التعليمية: لا تعطِ الحل النهائي فوراً، بل اشرح الخطوة الأولى بمثال بسيط واختم بسؤال توجيهي واحد."
                } else {
                    ""
                })

        val promptBody = buildString {
            if (!attachmentName.isNullOrBlank()) {
                append("ملف مرفق: ").append(attachmentName).append('\n')
            }
            append(userText.ifBlank { "حلّل المرفق وساعدني في تنظيمه أو فهمه." })
        }

        val active = currentActiveModel()
        if (active.providerType != AiProviderType.FIREBASE_BUILTIN) {
            val byokHistory = history.takeLast(14).map { msg ->
                val labelPrefix = if (!msg.attachmentLabel.isNullOrBlank()) "[مرفق: ${msg.attachmentLabel}]\n" else ""
                ByokChatTurn(isFromUser = msg.isFromUser, text = labelPrefix + msg.text)
            }
            val inlineParts = if (attachmentBytes != null && !attachmentMimeType.isNullOrBlank()) {
                listOf(InlineBinaryAttachment(attachmentBytes, attachmentMimeType))
            } else {
                emptyList()
            }
            return byokClient.runAssistantToolsChat(
                modelOption = active,
                systemInstruction = instructionText,
                turns = byokHistory,
                userContentText = promptBody,
                inlineParts = inlineParts,
                onExecuteTool = onExecuteTool
            )
        }

        val assistantInstruction = content { text(instructionText) }
        val primaryAssistantModel = createModel(
            modelName = PRIMARY_MODEL,
            level = ThinkingLevel.LOW,
            instruction = assistantInstruction,
            tools = AssistantToolsConfig.assistantTools
        )
        val fallbackAssistantModel = createModel(
            modelName = FALLBACK_MODEL,
            level = ThinkingLevel.MINIMAL,
            instruction = assistantInstruction,
            tools = AssistantToolsConfig.assistantTools
        )

        val chatHistory = history.takeLast(14).map { msg ->
            content(if (msg.isFromUser) "user" else "model") {
                val labelPrefix = if (!msg.attachmentLabel.isNullOrBlank()) "[مرفق: ${msg.attachmentLabel}]\n" else ""
                text(labelPrefix + msg.text)
            }
        }

        val initialUserContent = content("user") {
            if (attachmentBytes != null && !attachmentMimeType.isNullOrBlank()) {
                inlineData(attachmentBytes, attachmentMimeType)
            }
            text(promptBody)
        }

        val executedActions = mutableListOf<AssistantAction>()
        val finalReplyText = runWithFallback(primaryAssistantModel, fallbackAssistantModel) { model ->
            withTimeout(45_000L) {
                val chat = model.startChat(history = chatHistory)
                var response = chat.sendMessage(initialUserContent)
                var rounds = 0
                while (response.functionCalls.isNotEmpty() && rounds < 5) {
                    rounds++
                    val calls = response.functionCalls
                    val toolParts = mutableListOf<FunctionResponsePart>()
                    for (call in calls) {
                        val argsObj = runCatching {
                            JSONObject(JsonObject(call.args).toString())
                        }.getOrDefault(JSONObject())
                        val exec = onExecuteTool(call.name, argsObj)
                        exec.action?.let { executedActions.add(it) }
                        toolParts.add(
                            FunctionResponsePart(
                                name = call.name,
                                response = exec.responseJson,
                                id = call.id
                            )
                        )
                    }
                    val functionTurn = Content(role = "user", parts = toolParts.toList())
                    response = chat.sendMessage(functionTurn)
                }
                response.text?.trim().orEmpty()
            }
        }

        val resolvedText = finalReplyText.ifBlank {
            if (executedActions.isNotEmpty()) {
                executedActions.joinToString("\n") { "• ${it.summary}" }
            } else {
                "تمت معالجة طلبك."
            }
        }
        return AssistantChatReply(
            text = resolvedText,
            actions = executedActions.distinctBy { "${it.type}_${it.summary}" }
        )
    }

    suspend fun analyzeUniversityNews(
        institutionName: String,
        rawItems: List<RawNewsItem>,
        alertKeywords: List<String>
    ): List<AnalyzedNewsItem> {
        val itemsText = rawItems.take(12).mapIndexed { index, item ->
            "${index + 1}. العنوان: ${item.title}\nالرابط: ${item.url}\nالتاريخ: ${item.publishedLabel}\nالمقتطف: ${item.description.take(350)}"
        }.joinToString("\n\n")
        val promptText =
            "حلّل الأخبار التالية الواردة من «$institutionName». لخّص كل خبر بالعربية في جملتين، وحدد `important = true` " +
                "إذا كان الخبر يتعلق بالاختبارات، الجداول، التسجيل، المنح، القرارات الأكاديمية العاجلة، أو الكلمات المفتاحية: ${alertKeywords.joinToString(", ")}.\n\n$itemsText"
        val json = JSONObject(
            streamStructuredJson(
                primary = primaryNewsModel,
                fallback = fallbackNewsModel,
                promptText = promptText,
                jsonShapeGuide = """{"articles": [{"title": string, "summary": string, "url": string, "publishedLabel": string, "important": boolean}]}"""
            )
        )
        val arr = json.optJSONArray("articles") ?: JSONArray()
        return (0 until arr.length()).mapNotNull { idx ->
            val obj = arr.optJSONObject(idx) ?: return@mapNotNull null
            val title = obj.optString("title").trim()
            if (title.isEmpty()) return@mapNotNull null
            AnalyzedNewsItem(
                title = title,
                summary = obj.optString("summary"),
                url = obj.optString("url"),
                publishedLabel = obj.optString("publishedLabel").ifBlank { "حديث" },
                important = obj.optBoolean("important", false)
            )
        }
    }

    suspend fun smartAnswerFromCorpus(
        query: String,
        corpusContext: String
    ): String {
        val promptText =
            "بناءً على بيانات الطالب المخزنة أدناه (محاضرات، مناهج، جدول مذاكرة، أخبار)، أجب بسرعة ودقة عن استفسار البحث الذكي التالي:\n" +
                "الاستفسار: $query\n\nالبيانات المتاحة:\n${corpusContext.take(24_000)}"
        val active = currentActiveModel()
        if (active.providerType != AiProviderType.FIREBASE_BUILTIN) {
            var latest = ""
            byokClient.streamChat(
                modelOption = active,
                systemInstruction = SYSTEM_INSTRUCTION_DEFAULT,
                turns = emptyList(),
                userQuestion = promptText
            ).collect { chunk -> latest = chunk }
            return latest
        }
        val prompt = content { text(promptText) }
        return runWithFallback(primaryChatModel, fallbackChatModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }
    }

    suspend fun generateLectureFlashcards(
        lectureTitle: String,
        summary: String,
        transcript: String,
        pdfBytes: ByteArray? = null
    ): List<FlashcardItem> {
        val sourceContext = buildString {
            if (summary.isNotBlank()) append("الملخص:\n${summary.take(5_000)}\n\n")
            if (transcript.isNotBlank()) append("النص:\n${transcript.take(12_000)}")
        }
        val promptText =
            "بناءً على «$lectureTitle»، أنشئ 8 إلى 10 بطاقات استذكار (Flashcards) مركزة للمراجعة السريعة: " +
                "اجعل front سؤالاً مختصراً أو مصطلحاً علمياً واضحاً، واجعل back إجابة مباشرة أو تعريفاً دقيقاً وموجزاً.\n" +
                sourceContext
        val inline = if (pdfBytes != null && pdfBytes.size <= 20 * 1024 * 1024) {
            listOf(InlineBinaryAttachment(pdfBytes, "application/pdf"))
        } else {
            emptyList()
        }
        val json = JSONObject(
            streamStructuredJson(
                primary = primaryFlashcardsModel,
                fallback = fallbackFlashcardsModel,
                promptText = promptText,
                jsonShapeGuide = """{"cards": [{"front": string, "back": string}]}""",
                inlineParts = inline
            )
        )
        val arr = json.optJSONArray("cards") ?: JSONArray()
        return (0 until arr.length()).take(10).mapNotNull { idx ->
            val obj = arr.optJSONObject(idx) ?: return@mapNotNull null
            val front = obj.optString("front").trim()
            val back = obj.optString("back").trim()
            if (front.isEmpty() || back.isEmpty()) return@mapNotNull null
            FlashcardItem(id = "fc_$idx", front = front, back = back)
        }
    }

    suspend fun generateLectureQuiz(
        lectureTitle: String,
        summary: String,
        transcript: String,
        pdfBytes: ByteArray? = null
    ): List<QuizQuestionItem> {
        val sourceContext = buildString {
            if (summary.isNotBlank()) append("الملخص:\n${summary.take(5_000)}\n\n")
            if (transcript.isNotBlank()) append("النص:\n${transcript.take(12_000)}")
        }
        val promptText =
            "بناءً على «$lectureTitle»، أنشئ اختباراً سريعاً من 5 أسئلة اختيار من متعدد دقيقة (4 خيارات لكل سؤال) " +
                "مع توضيح موجز في سطر واحد لسبب الإجابة الصحيحة:\n" +
                sourceContext
        val inline = if (pdfBytes != null && pdfBytes.size <= 20 * 1024 * 1024) {
            listOf(InlineBinaryAttachment(pdfBytes, "application/pdf"))
        } else {
            emptyList()
        }
        val json = JSONObject(
            streamStructuredJson(
                primary = primaryQuizModel,
                fallback = fallbackQuizModel,
                promptText = promptText,
                jsonShapeGuide = """{"questions": [{"question": string, "options": [string, string, string, string], "correctIndex": int, "explanation": string}]}""",
                inlineParts = inline
            )
        )
        val arr = json.optJSONArray("questions") ?: JSONArray()
        return (0 until arr.length()).take(5).mapNotNull { idx ->
            val obj = arr.optJSONObject(idx) ?: return@mapNotNull null
            val question = obj.optString("question").trim()
            val optArr = obj.optJSONArray("options") ?: JSONArray()
            val options = (0 until optArr.length()).mapNotNull { i ->
                optArr.optString(i).trim().takeIf { it.isNotEmpty() }
            }
            if (question.isEmpty() || options.size < 2) return@mapNotNull null
            val correctIdx = obj.optInt("correctIndex", 0).coerceIn(0, options.lastIndex)
            QuizQuestionItem(
                id = "q_$idx",
                question = question,
                options = options,
                correctIndex = correctIdx,
                explanation = obj.optString("explanation").trim()
            )
        }
    }

    suspend fun generateAudioOverview(
        title: String,
        summary: String,
        keyPoints: List<String>
    ): List<PodcastTurn> {
        val pointsBlock = if (keyPoints.isEmpty()) "" else "\nالنقاط الأساسية:\n" + keyPoints.joinToString("\n• ")
        val promptText =
            "حوّل ملخص موضوع «$title» إلى نص صوتي قصير، طبيعي ومباشر بالعربية السلسة يلخّص أهم الأفكار والخلاصات " +
                "وكأن زميل مذاكرة ذكياً يشرحها لصديقه بوضوح وهدوء، خالياً تماماً من الرموز أو علامات الماركداون أو الحشو:\n" +
                "${summary.take(5000)}$pointsBlock"
        val json = JSONObject(
            streamStructuredJson(
                primary = primaryPodcastModel,
                fallback = fallbackPodcastModel,
                promptText = promptText,
                jsonShapeGuide = """{"dialogue": [{"speaker": "رفيق", "line": string}]}"""
            )
        )
        val arr = json.optJSONArray("dialogue") ?: JSONArray()
        return (0 until arr.length()).mapNotNull { idx ->
            val obj = arr.optJSONObject(idx) ?: return@mapNotNull null
            val line = obj.optString("line").trim()
            if (line.isEmpty()) return@mapNotNull null
            PodcastTurn(
                speaker = obj.optString("speaker").ifBlank { "رفيق" },
                line = line
            )
        }
    }

    suspend fun generateMindMap(
        title: String,
        summary: String,
        contentText: String,
        pdfBytes: ByteArray? = null
    ): MindMapGraph {
        val promptText =
            "أنشئ خريطة ذهنية هيكلية نظيفة ومختصرة لموضوع «$title» تربط المفهوم المركزي (level 0, id='n0') بالفروع الرئيسية (level 1) والتفاصيل المهمة (level 2). " +
                "التزم بعناوين قصيرة (2-4 كلمات للعقدة).\n" +
                "الملخص:\n${summary.take(3500)}\n${contentText.take(4000)}"
        val inline = if (pdfBytes != null && pdfBytes.size <= 20 * 1024 * 1024) {
            listOf(InlineBinaryAttachment(pdfBytes, "application/pdf"))
        } else {
            emptyList()
        }
        val json = JSONObject(
            streamStructuredJson(
                primary = primaryMindMapModel,
                fallback = fallbackMindMapModel,
                promptText = promptText,
                jsonShapeGuide = """{"title": string, "nodes": [{"id": string, "label": string, "level": int}], "edges": [{"fromId": string, "toId": string}]}""",
                inlineParts = inline
            )
        )
        val nodesArr = json.optJSONArray("nodes") ?: JSONArray()
        val edgesArr = json.optJSONArray("edges") ?: JSONArray()
        val nodes = (0 until nodesArr.length()).mapNotNull { idx ->
            val obj = nodesArr.optJSONObject(idx) ?: return@mapNotNull null
            val id = obj.optString("id").trim()
            val label = obj.optString("label").trim()
            if (id.isEmpty() || label.isEmpty()) return@mapNotNull null
            MindMapNode(id = id, label = label, level = obj.optInt("level", 1).coerceIn(0, 2))
        }
        val edges = (0 until edgesArr.length()).mapNotNull { idx ->
            val obj = edgesArr.optJSONObject(idx) ?: return@mapNotNull null
            val from = obj.optString("fromId").trim()
            val to = obj.optString("toId").trim()
            if (from.isEmpty() || to.isEmpty()) return@mapNotNull null
            MindMapEdge(fromId = from, toId = to)
        }
        return MindMapGraph(
            title = json.optString("title").ifBlank { title },
            nodes = nodes,
            edges = edges
        )
    }

    suspend fun generateQuickExam(
        title: String,
        summary: String,
        contentText: String
    ): List<ExamQuestionItem> {
        val promptText =
            "بناءً على مادة «$title»، أنشئ اختباراً سريعاً من 5 أسئلة متنوعة (3 أسئلة اختيار من متعدد MCQ بأربعة خيارات، وسؤالين صح/خطأ TRUE_FALSE بخيارين: ['صح', 'خطأ']). " +
                "حدد لكل سؤال سبب الإجابة الصحيحة وموضوع السؤال في topicTag.\n" +
                "المحتوى:\n${summary.take(4000)}\n${contentText.take(8000)}"
        val json = JSONObject(
            streamStructuredJson(
                primary = primaryQuickExamModel,
                fallback = fallbackQuickExamModel,
                promptText = promptText,
                jsonShapeGuide = """{"questions": [{"type": "MCQ|TRUE_FALSE", "question": string, "options": [string], "correctIndex": int, "explanation": string, "topicTag": string}]}"""
            )
        )
        val arr = json.optJSONArray("questions") ?: JSONArray()
        return (0 until arr.length()).take(5).mapNotNull { idx ->
            val obj = arr.optJSONObject(idx) ?: return@mapNotNull null
            val type = ExamQuestionType.fromRaw(obj.optString("type"))
            val question = obj.optString("question").trim()
            val optArr = obj.optJSONArray("options") ?: JSONArray()
            val rawOptions = (0 until optArr.length()).mapNotNull { i ->
                optArr.optString(i).trim().takeIf { it.isNotEmpty() }
            }
            val options = if (type == ExamQuestionType.TRUE_FALSE && rawOptions.size < 2) {
                listOf("صح", "خطأ")
            } else {
                rawOptions
            }
            if (question.isEmpty() || options.size < 2) return@mapNotNull null
            ExamQuestionItem(
                id = "ex_$idx",
                type = type,
                question = question,
                options = options,
                correctIndex = obj.optInt("correctIndex", 0).coerceIn(0, options.lastIndex),
                explanation = obj.optString("explanation").trim(),
                topicTag = obj.optString("topicTag").ifBlank { title }
            )
        }
    }

    suspend fun compareLectureWithPdf(
        lectureTitle: String,
        transcript: String,
        lectureSummary: String,
        pdfTitle: String,
        pdfBytes: ByteArray?,
        pdfSummary: String
    ): List<String> {
        val lectureContext = buildString {
            if (transcript.isNotBlank()) {
                append("تفريغ المحاضرة:\n${transcript.take(18_000)}\n\n")
            }
            if (lectureSummary.isNotBlank()) {
                append("ملخص المحاضرة:\n${lectureSummary.take(6_000)}")
            }
        }
        val active = currentActiveModel()
        val attachPdfInline = pdfBytes != null &&
            pdfBytes.size <= 20 * 1024 * 1024 &&
            active.providerType != AiProviderType.OPENAI_COMPATIBLE
        val promptText =
            "قارن بدقة بين محتوى المحاضرة «$lectureTitle» وبين المنهج المرفق «$pdfTitle».\n" +
                (if (!attachPdfInline) "ملخص المنهج المتاح:\n${pdfSummary.take(8_000)}\n\n" else "") +
                "المطلوب فقط: استخرج في extraNotes النقاط والمفاهيم الإضافية، أو الأمثلة العملية، أو تلميحات وتنبيهات الامتحان التي ذكرها المحاضر في المحاضرة وليست موجودة في ملف الـ PDF.\n" +
                "قواعد صارمة:\n" +
                "- كل عنصر جملة عربية مركزة ومباشرة (بدون مقدمات أو عبارات تمهيدية).\n" +
                "- إذا لم تجد أي إضافات خارج المنهج، أعد مصفوفة فارغة [].\n\n" +
                lectureContext
        val inline = if (attachPdfInline && pdfBytes != null) {
            listOf(InlineBinaryAttachment(pdfBytes, "application/pdf"))
        } else {
            emptyList()
        }
        val json = JSONObject(
            streamStructuredJson(
                primary = primaryComparisonModel,
                fallback = fallbackComparisonModel,
                promptText = promptText,
                jsonShapeGuide = """{"extraNotes": [string]}""",
                inlineParts = inline
            )
        )
        val arr = json.optJSONArray("extraNotes") ?: JSONArray()
        return (0 until arr.length()).take(15).mapNotNull { idx ->
            arr.optString(idx).trim().takeIf { it.isNotEmpty() }
        }
    }

    suspend fun generateRapidReviewQuestions(
        title: String,
        summary: String,
        contentText: String,
        pdfBytes: ByteArray? = null
    ): List<RapidReviewItem> {
        val promptText =
            "بناءً على «$title»، أنشئ 3 أسئلة مراجعة سريعة (لجلسة 3 دقائق) مع تلميح بطاقة استذكار لكل سؤال.\n" +
                "الملخص:\n${summary.take(3500)}\n" +
                (if (contentText.isNotBlank()) "المحتوى:\n${contentText.take(6000)}" else "")
        val inline = if (pdfBytes != null && pdfBytes.size <= 20 * 1024 * 1024) {
            listOf(InlineBinaryAttachment(pdfBytes, "application/pdf"))
        } else {
            emptyList()
        }
        val json = JSONObject(
            streamStructuredJson(
                primary = primaryRapidReviewModel,
                fallback = fallbackRapidReviewModel,
                promptText = promptText,
                jsonShapeGuide = """{"items": [{"cueFront": string, "cueBack": string, "question": string, "options": [string, string, string, string], "correctIndex": int, "explanation": string}]}""",
                inlineParts = inline
            )
        )
        val arr = json.optJSONArray("items") ?: JSONArray()
        return (0 until arr.length()).take(3).mapNotNull { idx ->
            val obj = arr.optJSONObject(idx) ?: return@mapNotNull null
            val question = obj.optString("question").trim()
            val optArr = obj.optJSONArray("options") ?: JSONArray()
            val options = (0 until optArr.length()).mapNotNull { i ->
                optArr.optString(i).trim().takeIf { it.isNotEmpty() }
            }
            if (question.isEmpty() || options.size < 2) return@mapNotNull null
            RapidReviewItem(
                id = "rr_$idx",
                cueFront = obj.optString("cueFront").trim().ifBlank { "تلميح ${idx + 1}" },
                cueBack = obj.optString("cueBack").trim(),
                question = question,
                options = options,
                correctIndex = obj.optInt("correctIndex", 0).coerceIn(0, options.lastIndex),
                explanation = obj.optString("explanation").trim()
            )
        }
    }
}
