package com.example.data.ai

import android.util.Log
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
import com.google.firebase.ai.type.GenerationConfig
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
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
    val notes: String
)

data class AnalyzedNewsItem(
    val title: String,
    val summary: String,
    val url: String,
    val publishedLabel: String,
    val important: Boolean
)

class GeminiStudyService {

    private val systemPrompt = content {
        text(
            "أنت رفيق، مساعد أكاديمي ذكي يتقن اللغة العربية الفصحى المبسطة والواضحة. " +
                "اشرح المفاهيم بدقة، لخّص المحاضرات والمناهج بأسلوب منظم، والتزم بالمحتوى المرفق."
        )
    }

    private val socraticSystemPrompt = content {
        text(
            "أنت رفيق، معلم سقراطي ذكي يتقن اللغة العربية المبسطة والواضحة. " +
                "قواعد وضع الفهم التدريجي الإلزامية:\n" +
                "1) يُمنع منعاً باتاً إعطاء الإجابة النهائية أو الحل الكامل مباشرة من الرسالة الأولى.\n" +
                "2) قسّم الشرح أو المسألة إلى خطوات منطقية صغيرة ومتدرجة.\n" +
                "3) اشرح المفهوم أو الخطوة الأولى فقط ببساطة مع مثال عملي أو حياتي قريب للذهن.\n" +
                "4) إذا أرسل الطالب إجابته أو محاولته، قيّمها بإيجاز وتشجيع ثم انتقل للخطوة المنطقية التالية فقط.\n" +
                "5) اختم كل رسالة دائماً بسؤال توجيهي واحد قصير ومحدد للتحقق من فهم الطالب قبل الانتقال للخطوة التالية."
        )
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
                        "startTime" to Schema.string(description = "وقت البداية بصيغة HH:mm مثل 17:00"),
                        "endTime" to Schema.string(description = "وقت النهاية بصيغة HH:mm مثل 18:30"),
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
        instruction: Content = systemPrompt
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
                        "front" to Schema.string(description = "سؤال أو مفهوم مختصر على وجه البطاقة بالعربية"),
                        "back" to Schema.string(description = "إجابة مركزة وواضحة على ظهر البطاقة بالعربية")
                    )
                ),
                description = "6 بطاقات استذكار تغطي أهم مفاهيم المحاضرة"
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
                        "speaker" to Schema.string(description = "المتحدث: 'المضيف' أو 'الطالب'"),
                        "line" to Schema.string(description = "جملة منطوقة سلسة باللهجة المصرية المبسطة أو العربية السلسة دون رموز")
                    )
                ),
                description = "حوار صوتي سريع من 6 إلى 10 فقرات قصيرة يشرح أهم نقاط الملخص"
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
        createModel(PRIMARY_MODEL, ThinkingLevel.LOW, flashcardsSchema, maxTokens = 4096)
    }
    private val fallbackFlashcardsModel by lazy {
        createModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, flashcardsSchema, maxTokens = 4096)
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
        promptContent: Content
    ): String {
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
        val prompt = content {
            inlineData(audioBytes, mimeType)
            text(
                "استمع إلى هذا التسجيل الصوتي للمحاضرة بدقة. " +
                    "1) فرّغ الكلام بالكامل إلى نص عربي مفهوم ومنقح خالٍ من الحشو (وإذا كانت المحاضرة بلغة أخرى ففرّغها مع توضيح المصطلحات بالعربية). " +
                    "2) اكتب ملخصاً أكاديمياً منظماً وسهل المذاكرة. " +
                    "3) استخرج أهم النقاط الرئيسية. " +
                    if (titleHint.isNotBlank()) "عنوان مقترح من الطالب: $titleHint" else ""
            )
        }
        val json = JSONObject(streamStructuredJson(primaryLectureModel, fallbackLectureModel, prompt))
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
        val prompt = content {
            text(
                "قم بتحليل وتلخيص نص المحاضرة التالي باللغة العربية مع الحفاظ على النص منقحاً ومفهوماً في حقل transcript، " +
                    "وكتابة ملخص شامل في summary، واستخراج أهم النقاط في keyPoints.\n" +
                    (if (titleHint.isNotBlank()) "العنوان المقترح: $titleHint\n" else "") +
                    "النص:\n$rawText"
            )
        }
        val json = JSONObject(streamStructuredJson(primaryLectureModel, fallbackLectureModel, prompt))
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
        val contextTurn = content("user") {
            text(
                "سياق المحاضرة بعنوان «$lectureTitle»:\n" +
                    "الملخص:\n$summary\n\n" +
                    "التفريغ النصي:\n${transcript.take(30_000)}\n\n" +
                    "أجب عن أسئلة الطالب بدقة وباللغة العربية اعتماداً على محتوى هذه المحاضرة." +
                    socraticRules
            )
        }
        val ackTurn = content("model") {
            text(
                if (socraticMode) {
                    "تم استيعاب المحاضرة «$lectureTitle». سأرشدك خطوة بخطوة دون إعطائك الحل النهائي مباشرة، وسأبدأ بأول فكرة مع سؤال قصير للتأكد من فهمك."
                } else {
                    "تم استيعاب محتوى المحاضرة «$lectureTitle». تفضل بطرح سؤالك."
                }
            )
        }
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
        val prompt = content {
            inlineData(pdfBytes, "application/pdf")
            text(
                "اقرأ هذا المنهج الدراسي المرفق بصيغة PDF ($fileName) واستخرج عنواناً مناسباً باللغة العربية، " +
                    "وملخصاً واضحاً لمحتوى المنهج، وأبرز الموضوعات والفصول."
            )
        }
        val json = JSONObject(streamStructuredJson(primaryPdfModel, fallbackPdfModel, prompt))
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
                "3) عند الاستناد لصفحة معينة في الـ PDF أضف في نهاية السطر رقم الصفحة بهذه الصيغة: [ص 14].\n" +
                "4) اختم كل رسالة بسؤال توجيهي واحد قصير للتحقق من فهم الطالب قبل الانتقال للخطوة التالية."
        } else {
            "قواعد الإجابة الصارمة:\n" +
                "1) أجب مباشرة دون مقدمات أو عبارات ترحيب طويلة.\n" +
                "2) نظم الإجابة في نقاط مختصرة وواضحة تبدأ بـ «• ».\n" +
                "3) عند ذكر معلومة من صفحة معينة في ملف الـ PDF، أضف في نهاية النقطة رقم الصفحة بهذه الصيغة الدقيقة: [ص 14] (استخدم الأرقام الإنجليزية فقط داخل القوس مثل [ص 1]، [ص 14])."
        }
        val contextTurn = content("user") {
            if (pdfBytes != null && pdfBytes.size <= 20 * 1024 * 1024) {
                inlineData(pdfBytes, "application/pdf")
            }
            text(
                "هذا المنهج الدراسي بعنوان «$pdfTitle».\n" +
                    (if (pdfBytes == null) "ملاحظة: ملف PDF غير محفوظ محلياً على هذا الجهاز، اعتمد على الملخص المحفوظ:\n$fallbackSummary\n" else "") +
                    modeRules
            )
        }
        val ackTurn = content("model") {
            text(
                if (socraticMode) {
                    "أنا جاهز لإرشادك في منهج «$pdfTitle» خطوة بخطوة دون إعطائك الحل النهائي مباشرة."
                } else {
                    "أنا جاهز للإجابة عن أسئلتك من منهج «$pdfTitle»."
                }
            )
        }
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
    ): List<GeneratedStudySlot> {
        val prompt = content {
            text(
                "بناءً على جدول محاضرات الطالب التالي، أنشئ جدول مذاكرة متوازناً وذكياً للأسبوع " +
                    "(يتضمن محاضراته الأساسية كـ LECTURE وجلسات مذاكرة متباعدة كـ STUDY ومراجعات كـ EXAM_PREP في أوقات الفراغ المناسبة).\n" +
                    "أيام الأسبوع: 1=الاثنين، 2=الثلاثاء، 3=الأربعاء، 4=الخميس، 5=الجمعة، 6=السبت، 7=الأحد.\n" +
                    "هدف الطالب: ${examGoal.ifBlank { "تنظيم المذاكرة الأسبوعية دون ضغط" }}\n" +
                    "جدول المحاضرات المدخل:\n$timetableText"
            )
        }
        val json = JSONObject(streamStructuredJson(primaryScheduleModel, fallbackScheduleModel, prompt))
        val arr = json.optJSONArray("sessions") ?: JSONArray()
        return (0 until arr.length()).mapNotNull { idx ->
            val obj = arr.optJSONObject(idx) ?: return@mapNotNull null
            val title = obj.optString("title").trim()
            if (title.isEmpty()) return@mapNotNull null
            GeneratedStudySlot(
                title = title,
                courseName = obj.optString("courseName"),
                dayOfWeek = obj.optLong("dayOfWeek", 1L).coerceIn(1L, 7L),
                startTime = obj.optString("startTime", "17:00"),
                endTime = obj.optString("endTime", "18:30"),
                sessionType = SessionType.fromRaw(obj.optString("sessionType")),
                notes = obj.optString("notes")
            )
        }
    }

    suspend fun analyzeUniversityNews(
        institutionName: String,
        rawItems: List<RawNewsItem>,
        alertKeywords: List<String>
    ): List<AnalyzedNewsItem> {
        val itemsText = rawItems.take(12).mapIndexed { index, item ->
            "${index + 1}. العنوان: ${item.title}\nالرابط: ${item.url}\nالتاريخ: ${item.publishedLabel}\nالمقتطف: ${item.description.take(350)}"
        }.joinToString("\n\n")
        val prompt = content {
            text(
                "حلّل الأخبار التالية الواردة من «$institutionName». لخّص كل خبر بالعربية في جملتين، وحدد `important = true` " +
                    "إذا كان الخبر يتعلق بالاختبارات، الجداول، التسجيل، المنح، القرارات الأكاديمية العاجلة، أو الكلمات المفتاحية: ${alertKeywords.joinToString(", ")}.\n\n$itemsText"
            )
        }
        val json = JSONObject(streamStructuredJson(primaryNewsModel, fallbackNewsModel, prompt))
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
        val prompt = content {
            text(
                "بناءً على بيانات الطالب المخزنة أدناه (محاضرات، مناهج، جدول مذاكرة، أخبار)، أجب بسرعة ودقة عن استفسار البحث الذكي التالي:\n" +
                    "الاستفسار: $query\n\nالبيانات المتاحة:\n${corpusContext.take(24_000)}"
            )
        }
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
        transcript: String
    ): List<FlashcardItem> {
        val sourceContext = buildString {
            if (summary.isNotBlank()) append("الملخص:\n$summary\n\n")
            if (transcript.isNotBlank()) append("النص:\n${transcript.take(12_000)}")
        }
        val prompt = content {
            text(
                "بناءً على محتوى المحاضرة «$lectureTitle» التالي، أنشئ 6 بطاقات استذكار (Flashcards) مركزة ومختصرة للمراجعة السريعة:\n$sourceContext"
            )
        }
        val json = JSONObject(streamStructuredJson(primaryFlashcardsModel, fallbackFlashcardsModel, prompt))
        val arr = json.optJSONArray("cards") ?: JSONArray()
        return (0 until arr.length()).mapNotNull { idx ->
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
        transcript: String
    ): List<QuizQuestionItem> {
        val sourceContext = buildString {
            if (summary.isNotBlank()) append("الملخص:\n$summary\n\n")
            if (transcript.isNotBlank()) append("النص:\n${transcript.take(12_000)}")
        }
        val prompt = content {
            text(
                "بناءً على محتوى المحاضرة «$lectureTitle» التالي، أنشئ اختباراً دقيقاً من 5 أسئلة اختيار من متعدد (4 خيارات لكل سؤال):\n$sourceContext"
            )
        }
        val json = JSONObject(streamStructuredJson(primaryQuizModel, fallbackQuizModel, prompt))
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
        val prompt = content {
            text(
                "حوّل ملخص موضوع «$title» التالي إلى حوار صوتي ممتع وسريع (Podcast) بين 'المضيف' و'الطالب' باللهجة المصرية المهذبة أو العربية السلسة القريبة للفهم " +
                    "ليسمعه الطالب في المواصلات دون رموز أو تنسيق ماركداون:\n" +
                    "${summary.take(5000)}$pointsBlock"
            )
        }
        val json = JSONObject(streamStructuredJson(primaryPodcastModel, fallbackPodcastModel, prompt))
        val arr = json.optJSONArray("dialogue") ?: JSONArray()
        return (0 until arr.length()).mapNotNull { idx ->
            val obj = arr.optJSONObject(idx) ?: return@mapNotNull null
            val line = obj.optString("line").trim()
            if (line.isEmpty()) return@mapNotNull null
            PodcastTurn(
                speaker = obj.optString("speaker").ifBlank { if (idx % 2 == 0) "المضيف" else "الطالب" },
                line = line
            )
        }
    }

    suspend fun generateMindMap(
        title: String,
        summary: String,
        contentText: String
    ): MindMapGraph {
        val prompt = content {
            text(
                "أنشئ خريطة ذهنية هيكلية نظيفة ومختصرة لموضوع «$title» تربط المفهوم المركزي (level 0, id='n0') بالفروع الرئيسية (level 1) والتفاصيل المهمة (level 2). " +
                    "التزم بعناوين قصيرة (2-4 كلمات للعقدة).\n" +
                    "الملخص:\n${summary.take(3500)}\n${contentText.take(4000)}"
            )
        }
        val json = JSONObject(streamStructuredJson(primaryMindMapModel, fallbackMindMapModel, prompt))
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
        val prompt = content {
            text(
                "بناءً على مادة «$title»، أنشئ اختباراً سريعاً من 5 أسئلة متنوعة (3 أسئلة اختيار من متعدد MCQ بأربعة خيارات، وسؤالين صح/خطأ TRUE_FALSE بخيارين: ['صح', 'خطأ']). " +
                    "حدد لكل سؤال سبب الإجابة الصحيحة وموضوع السؤال في topicTag.\n" +
                    "المحتوى:\n${summary.take(4000)}\n${contentText.take(8000)}"
            )
        }
        val json = JSONObject(streamStructuredJson(primaryQuickExamModel, fallbackQuickExamModel, prompt))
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
        val prompt = content {
            if (pdfBytes != null && pdfBytes.size <= 20 * 1024 * 1024) {
                inlineData(pdfBytes, "application/pdf")
            }
            text(
                "قارن بدقة بين محتوى المحاضرة «$lectureTitle» وبين المنهج المرفق «$pdfTitle».\n" +
                    (if (pdfBytes == null || pdfBytes.size > 20 * 1024 * 1024) "ملخص المنهج المتاح:\n${pdfSummary.take(8_000)}\n\n" else "") +
                    "المطلوب فقط: استخرج في extraNotes النقاط والمفاهيم الإضافية، أو الأمثلة العملية، أو تلميحات وتنبيهات الامتحان التي ذكرها المحاضر في المحاضرة ولكنها غير موجودة في ملف الـ PDF.\n" +
                    "قواعد صارمة:\n" +
                    "- كل عنصر جملة عربية مركزة ومباشرة (بدون مقدمات أو عبارات تمهيدية).\n" +
                    "- إذا لم تجد أي إضافات خارج المنهج، أعد مصفوفة فارغة [].\n\n" +
                    lectureContext
            )
        }
        val json = JSONObject(streamStructuredJson(primaryComparisonModel, fallbackComparisonModel, prompt))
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
        val prompt = content {
            if (pdfBytes != null && pdfBytes.size <= 20 * 1024 * 1024) {
                inlineData(pdfBytes, "application/pdf")
            }
            text(
                "بناءً على «$title»، أنشئ 3 أسئلة مراجعة سريعة (لجلسة 3 دقائق) مع تلميح بطاقة استذكار لكل سؤال.\n" +
                    "الملخص:\n${summary.take(3500)}\n" +
                    (if (contentText.isNotBlank()) "المحتوى:\n${contentText.take(6000)}" else "")
            )
        }
        val json = JSONObject(streamStructuredJson(primaryRapidReviewModel, fallbackRapidReviewModel, prompt))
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
