package com.example.data.ai

import com.example.data.model.AssistantAction
import com.google.firebase.ai.type.FunctionDeclaration
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.Tool
import kotlinx.serialization.json.JsonObject

data class ToolExecutionResult(
    val responseJson: JsonObject,
    val action: AssistantAction? = null
)

data class AssistantChatReply(
    val text: String,
    val actions: List<AssistantAction> = emptyList()
)

object AssistantToolsConfig {
    const val TOOL_SAVE_TIMETABLE = "save_study_timetable"
    const val TOOL_ADD_NEWS_SOURCE = "add_campus_news_source"
    const val TOOL_SAVE_LECTURE = "save_lecture_summary"
    const val TOOL_SAVE_PDF = "save_curriculum_pdf"
    const val TOOL_CREATE_STUDY_TASK = "create_study_task"

    val assistantTools: List<Tool> by lazy {
        listOf(
            Tool.functionDeclarations(
                listOf(
                    FunctionDeclaration(
                        name = TOOL_SAVE_TIMETABLE,
                        description = "يستخرج جدول المحاضرات أو جدول المذاكرة من نص أو صورة أو ملف PDF ويحفظ المواعيد مباشرة في جدول الطالب (StudyPlanner).",
                        parameters = mapOf(
                            "sessions" to Schema.array(
                                items = Schema.obj(
                                    properties = mapOf(
                                        "title" to Schema.string(description = "اسم المحاضرة أو جلسة المذاكرة"),
                                        "courseName" to Schema.string(description = "اسم المادة الدراسية"),
                                        "dayOfWeek" to Schema.integer(description = "رقم اليوم: 1=الاثنين، 2=الثلاثاء، 3=الأربعاء، 4=الخميس، 5=الجمعة، 6=السبت، 7=الأحد"),
                                        "startTime" to Schema.string(description = "وقت البداية بصيغة HH:mm مثل 09:00"),
                                        "endTime" to Schema.string(description = "وقت النهاية بصيغة HH:mm مثل 11:00"),
                                        "room" to Schema.string(description = "القاعة أو المدرج أو المعمل إن وجد"),
                                        "lecturer" to Schema.string(description = "اسم الدكتور أو المحاضر إن وجد"),
                                        "sessionType" to Schema.enumeration(
                                            values = listOf("LECTURE", "STUDY", "EXAM_PREP"),
                                            description = "نوع الجلسة"
                                        ),
                                        "notes" to Schema.string(description = "ملاحظات إضافية مختصرة")
                                    ),
                                    optionalProperties = listOf("courseName", "endTime", "room", "lecturer", "sessionType", "notes")
                                ),
                                description = "قائمة المحاضرات أو الجلسات المستخرجة من الجدول"
                            )
                        ),
                        optionalParameters = emptyList()
                    ),
                    FunctionDeclaration(
                        name = TOOL_ADD_NEWS_SOURCE,
                        description = "يضيف جامعة أو معهد أو رابط موقع/صفحة جامعية إلى قسم أخبار الجامعة (CampusNews) ويجلب آخر الأخبار فوراً.",
                        parameters = mapOf(
                            "institutionName" to Schema.string(description = "اسم الجامعة أو الكلية أو المعهد بالعربية أو الإنجليزية"),
                            "feedUrl" to Schema.string(description = "رابط الموقع أو الصفحة إن وجد، أو اتركه مطابقاً لاسم الجامعة ليتم البحث عبر الأخبار تلقائياً"),
                            "alertKeywords" to Schema.array(
                                items = Schema.string(),
                                description = "كلمات مفتاحية للتنبيه مثل الامتحانات، الجداول، النتائج"
                            )
                        ),
                        optionalParameters = listOf("feedUrl", "alertKeywords")
                    ),
                    FunctionDeclaration(
                        name = TOOL_SAVE_LECTURE,
                        description = "يحفظ ملخص محاضرة أو شرح نصي منسق في قسم المحاضرات (Lectures).",
                        parameters = mapOf(
                            "title" to Schema.string(description = "عنوان المحاضرة بالعربية"),
                            "courseName" to Schema.string(description = "اسم المادة الدراسية"),
                            "summary" to Schema.string(description = "ملخص منظم وواضح للمحاضرة"),
                            "keyPoints" to Schema.array(
                                items = Schema.string(),
                                description = "أهم النقاط الرئيسية"
                            ),
                            "transcript" to Schema.string(description = "النص الكامل للمحاضرة أو الملاحظات")
                        ),
                        optionalParameters = listOf("courseName", "keyPoints", "transcript")
                    ),
                    FunctionDeclaration(
                        name = TOOL_SAVE_PDF,
                        description = "يحفظ ملف PDF المرفق حالياً في مكتبة المناهج (PDFs) مع عنوان وملخص منظم عند طلب الطالب حفظ المنهج أو إضافته للمكتبة.",
                        parameters = mapOf(
                            "title" to Schema.string(description = "عنوان واضح لملف المنهج أو الكتاب"),
                            "summary" to Schema.string(description = "ملخص لمحتوى وأهم موضوعات الملف")
                        ),
                        optionalParameters = listOf("summary")
                    ),
                    FunctionDeclaration(
                        name = TOOL_CREATE_STUDY_TASK,
                        description = "يضيف مهمة مذاكرة واحدة أو موعد اختبار أو جلسة مراجعة محددة إلى الجدول الدراسي (StudyPlanner).",
                        parameters = mapOf(
                            "title" to Schema.string(description = "عنوان المهمة أو جلسة المذاكرة"),
                            "courseName" to Schema.string(description = "اسم المادة"),
                            "dayOfWeek" to Schema.integer(description = "رقم اليوم من 1 (الاثنين) إلى 7 (الأحد)"),
                            "startTime" to Schema.string(description = "وقت البداية HH:mm"),
                            "endTime" to Schema.string(description = "وقت النهاية HH:mm"),
                            "room" to Schema.string(description = "المكان أو القاعة إن وجد"),
                            "lecturer" to Schema.string(description = "اسم المحاضر إن وجد"),
                            "sessionType" to Schema.enumeration(
                                values = listOf("LECTURE", "STUDY", "EXAM_PREP"),
                                description = "نوع الجلسة"
                            ),
                            "notes" to Schema.string(description = "تفاصيل المهمة")
                        ),
                        optionalParameters = listOf("courseName", "startTime", "endTime", "room", "lecturer", "sessionType", "notes")
                    )
                )
            )
        )
    }
}
