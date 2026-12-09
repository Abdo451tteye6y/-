package com.example.data.model

enum class AiProviderType(
    val labelAr: String,
    val shortBadge: String,
    val defaultBaseUrl: String
) {
    FIREBASE_BUILTIN("رفيق المدمج", "مدمج", ""),
    GOOGLE_GEMINI("Google Gemini", "Gemini", "https://generativelanguage.googleapis.com/v1beta"),
    OPENAI_COMPATIBLE("OpenAI-Compatible", "OpenAI", "https://api.openai.com/v1");

    companion object {
        fun fromRaw(raw: String): AiProviderType =
            entries.firstOrNull { it.name == raw } ?: OPENAI_COMPATIBLE
    }
}

data class CustomAiModelConfig(
    val id: String,
    val displayName: String,
    val providerType: AiProviderType,
    val baseUrl: String,
    val modelId: String,
    val apiKey: String
)

data class AiModelOption(
    val id: String,
    val displayName: String,
    val subtitle: String,
    val providerType: AiProviderType,
    val baseUrl: String,
    val modelId: String,
    val apiKey: String = "",
    val isCustom: Boolean = false
)

object BuiltInAiModels {
    const val DEFAULT_PRO_ID = "builtin_rafiq_pro"
    const val DEFAULT_LITE_ID = "builtin_rafiq_lite"

    val defaults: List<AiModelOption> = listOf(
        AiModelOption(
            id = DEFAULT_PRO_ID,
            displayName = "Gemini Pro (رفيق)",
            subtitle = "الافتراضي • دقيق ومتوازن لجميع المهام",
            providerType = AiProviderType.FIREBASE_BUILTIN,
            baseUrl = "",
            modelId = "gemini-4-hydrogen",
            isCustom = false
        ),
        AiModelOption(
            id = DEFAULT_LITE_ID,
            displayName = "Gemini Flash Lite (رفيق)",
            subtitle = "الافتراضي • استجابة فائقة السرعة",
            providerType = AiProviderType.FIREBASE_BUILTIN,
            baseUrl = "",
            modelId = "gemini-3.5-flash-lite",
            isCustom = false
        )
    )
}
