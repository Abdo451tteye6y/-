package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.AiModelOption
import com.example.data.model.AiProviderType
import com.example.data.model.BuiltInAiModels
import com.example.data.model.CustomAiModelConfig
import com.example.ui.components.ThinIcons

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsBottomSheet(
    userEmail: String,
    nightReadingMode: Boolean,
    readingFontScale: Float,
    e2eeEnabled: Boolean,
    isE2eeUnlocked: Boolean,
    customModels: List<CustomAiModelConfig> = emptyList(),
    activeModel: AiModelOption = BuiltInAiModels.defaults.first(),
    onToggleNightReading: (Boolean) -> Unit,
    onFontScaleChange: (Float) -> Unit,
    onEnableE2ee: (String) -> Unit,
    onUnlockE2ee: (String) -> Boolean,
    onSelectActiveModel: (String) -> Unit = {},
    onSaveCustomModel: (
        existingId: String?,
        displayName: String,
        providerType: AiProviderType,
        baseUrl: String,
        modelId: String,
        apiKey: String
    ) -> Unit = { _, _, _, _, _, _ -> },
    onDeleteCustomModel: (String) -> Unit = {},
    onSignOut: () -> Unit,
    onDismiss: () -> Unit
) {
    var passphraseInput by remember { mutableStateOf("") }
    var showModelEditor by remember { mutableStateOf(false) }
    var editingModel by remember { mutableStateOf<CustomAiModelConfig?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Text(
                text = "الإعدادات",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface
            )

            Surface(
                color = MaterialTheme.colorScheme.background,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = ThinIcons.Spark,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "الحساب والمزامنة",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = userEmail.ifBlank { "حساب Google" },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // AI Models & Custom BYOK API Keys Section
            Surface(
                color = MaterialTheme.colorScheme.background,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Key,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "نماذج الذكاء الاصطناعي ومفاتيح API",
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 2
                            )
                        }
                    }

                    // Active Model Summary
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "النموذج النشط حالياً",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = activeModel.displayName,
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = if (activeModel.isCustom) "مخصص" else "مدمج",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    if (customModels.isEmpty()) {
                        Text(
                            text = "أضف مفتاحك الخاص (Google Gemini أو OpenAI-Compatible مثل NIM و Groq و OpenRouter) للتبديل السريع من داخل أي محادثة.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            customModels.forEach { custom ->
                                val isActive = activeModel.id == custom.id
                                val maskedKey = if (custom.apiKey.length > 4) {
                                    "••••${custom.apiKey.takeLast(4)}"
                                } else {
                                    "••••"
                                }
                                Surface(
                                    color = MaterialTheme.colorScheme.surface,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(
                                        width = 1.dp,
                                        color = if (isActive) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.outline
                                        }
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { onSelectActiveModel(custom.id) }
                                        .testTag("custom_model_card_${custom.id}")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Text(
                                                    text = custom.displayName,
                                                    style = MaterialTheme.typography.titleSmall.copy(
                                                        fontWeight = FontWeight.SemiBold
                                                    ),
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f, fill = false)
                                                )
                                                Surface(
                                                    color = MaterialTheme.colorScheme.background,
                                                    shape = RoundedCornerShape(6.dp),
                                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                                                ) {
                                                    Text(
                                                        text = custom.providerType.shortBadge,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                            Text(
                                                text = "${custom.modelId} • $maskedKey",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }

                                        if (isActive) {
                                            Icon(
                                                imageVector = Icons.Rounded.CheckCircle,
                                                contentDescription = "نشط",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier
                                                    .padding(horizontal = 4.dp)
                                                    .size(18.dp)
                                            )
                                        }

                                        IconButton(
                                            onClick = {
                                                editingModel = custom
                                                showModelEditor = true
                                            },
                                            modifier = Modifier
                                                .size(40.dp)
                                                .testTag("edit_custom_model_${custom.id}")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Edit,
                                                contentDescription = "تعديل النموذج",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = { onDeleteCustomModel(custom.id) },
                                            modifier = Modifier
                                                .size(40.dp)
                                                .testTag("delete_custom_model_${custom.id}")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.DeleteOutline,
                                                contentDescription = "حذف النموذج",
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            editingModel = null
                            showModelEditor = true
                        },
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                            .testTag("add_custom_ai_model_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "إضافة نموذج ومفتاح API",
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "الوضع الداكن",
                    style = MaterialTheme.typography.titleMedium
                )
                Switch(
                    checked = nightReadingMode,
                    onCheckedChange = onToggleNightReading,
                    modifier = Modifier.testTag("night_reading_switch")
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "حجم النص",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "${(readingFontScale * 100).toInt()}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Slider(
                    value = readingFontScale,
                    onValueChange = onFontScaleChange,
                    valueRange = 0.85f..1.40f,
                    colors = SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.primary,
                        activeTrackColor = MaterialTheme.colorScheme.primary
                    )
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline)

            Surface(
                color = MaterialTheme.colorScheme.background,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = ThinIcons.Lock,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "حماية الملاحظات",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    Text(
                        text = when {
                            e2eeEnabled && isE2eeUnlocked -> "القفل الخاص مفعل ومفتوح"
                            e2eeEnabled -> "أدخل كلمة المرور للفتح"
                            else -> "عيّن كلمة مرور لقفل محاضراتك"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (!e2eeEnabled || !isE2eeUnlocked) {
                        OutlinedTextField(
                            value = passphraseInput,
                            onValueChange = { passphraseInput = it },
                            placeholder = { Text("كلمة المرور (4 أحرف على الأقل)") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = {
                                if (e2eeEnabled) {
                                    if (onUnlockE2ee(passphraseInput)) passphraseInput = ""
                                } else {
                                    onEnableE2ee(passphraseInput)
                                    passphraseInput = ""
                                }
                            },
                            enabled = passphraseInput.length >= 4,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.secondary,
                                contentColor = MaterialTheme.colorScheme.onSecondary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                        ) {
                            Text(if (e2eeEnabled) "فتح القفل" else "تفعيل القفل")
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = onSignOut,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("sign_out_button")
            ) {
                Icon(
                    Icons.AutoMirrored.Rounded.Logout,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("تسجيل الخروج")
            }

            Spacer(modifier = Modifier.height(14.dp))
        }
    }

    if (showModelEditor) {
        CustomAiModelEditorDialog(
            initialConfig = editingModel,
            onSave = { displayName, providerType, baseUrl, modelId, apiKey ->
                onSaveCustomModel(
                    editingModel?.id,
                    displayName,
                    providerType,
                    baseUrl,
                    modelId,
                    apiKey
                )
                showModelEditor = false
                editingModel = null
            },
            onDismiss = {
                showModelEditor = false
                editingModel = null
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CustomAiModelEditorDialog(
    initialConfig: CustomAiModelConfig?,
    onSave: (
        displayName: String,
        providerType: AiProviderType,
        baseUrl: String,
        modelId: String,
        apiKey: String
    ) -> Unit,
    onDismiss: () -> Unit
) {
    var displayName by remember(initialConfig) {
        mutableStateOf(initialConfig?.displayName.orEmpty())
    }
    var providerType by remember(initialConfig) {
        mutableStateOf(initialConfig?.providerType ?: AiProviderType.OPENAI_COMPATIBLE)
    }
    var baseUrl by remember(initialConfig) {
        mutableStateOf(initialConfig?.baseUrl ?: providerType.defaultBaseUrl)
    }
    var modelId by remember(initialConfig) {
        mutableStateOf(initialConfig?.modelId.orEmpty())
    }
    var apiKey by remember(initialConfig) {
        mutableStateOf(initialConfig?.apiKey.orEmpty())
    }
    var showApiKey by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .padding(16.dp)
                .imePadding()
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (initialConfig == null) "إضافة نموذج مخصص (BYOK)" else "تعديل النموذج المخصص",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "إغلاق")
                    }
                }

                // 1. Display Name
                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it },
                    label = { Text("1. الاسم المعروض") },
                    placeholder = { Text("مثال: DeepSeek R1 أو Gemini Pro") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("byok_display_name_input")
                )

                // 2. Provider Type Toggle
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "2. نوع المزود",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.background,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            ProviderTypeSegment(
                                label = "Google Gemini",
                                selected = providerType == AiProviderType.GOOGLE_GEMINI,
                                onClick = {
                                    val prevDefault = providerType.defaultBaseUrl
                                    providerType = AiProviderType.GOOGLE_GEMINI
                                    if (baseUrl.isBlank() || baseUrl == prevDefault ||
                                        baseUrl in listOf(
                                            "https://integrate.api.nvidia.com/v1",
                                            "https://api.groq.com/openai/v1",
                                            "https://openrouter.ai/api/v1"
                                        )
                                    ) {
                                        baseUrl = AiProviderType.GOOGLE_GEMINI.defaultBaseUrl
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("byok_provider_gemini")
                            )
                            ProviderTypeSegment(
                                label = "OpenAI-Compatible",
                                selected = providerType == AiProviderType.OPENAI_COMPATIBLE,
                                onClick = {
                                    val prevDefault = providerType.defaultBaseUrl
                                    providerType = AiProviderType.OPENAI_COMPATIBLE
                                    if (baseUrl.isBlank() || baseUrl == prevDefault) {
                                        baseUrl = AiProviderType.OPENAI_COMPATIBLE.defaultBaseUrl
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("byok_provider_openai")
                            )
                        }
                    }
                }

                // 3. Base URL
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = baseUrl,
                        onValueChange = { baseUrl = it },
                        label = { Text("3. رابط الأساس (Base URL)") },
                        placeholder = { Text(providerType.defaultBaseUrl) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("byok_base_url_input")
                    )

                    if (providerType == AiProviderType.OPENAI_COMPATIBLE) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(
                                "OpenAI" to "https://api.openai.com/v1",
                                "NVIDIA NIM" to "https://integrate.api.nvidia.com/v1",
                                "Groq" to "https://api.groq.com/openai/v1",
                                "OpenRouter" to "https://openrouter.ai/api/v1"
                            ).forEach { (label, presetUrl) ->
                                val selectedPreset = baseUrl.trim().trimEnd('/') == presetUrl
                                Surface(
                                    color = if (selectedPreset) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.background
                                    },
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(
                                        1.dp,
                                        if (selectedPreset) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.outline
                                        }
                                    ),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { baseUrl = presetUrl }
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (selectedPreset) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // 4. Model ID & API Key
                OutlinedTextField(
                    value = modelId,
                    onValueChange = { modelId = it },
                    label = { Text("4. معرّف النموذج (Model ID)") },
                    placeholder = {
                        Text(
                            if (providerType == AiProviderType.GOOGLE_GEMINI) {
                                "gemini-2.5-flash"
                            } else {
                                "meta/llama-3.3-70b-instruct"
                            }
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("byok_model_id_input")
                )

                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text("مفتاح API") },
                    placeholder = { Text("أدخل مفتاح API الخاص بك") },
                    singleLine = true,
                    visualTransformation = if (showApiKey) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    trailingIcon = {
                        IconButton(onClick = { showApiKey = !showApiKey }) {
                            Icon(
                                imageVector = if (showApiKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = if (showApiKey) "إخفاء المفتاح" else "إظهار المفتاح"
                            )
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("byok_api_key_input")
                )

                val isValid = displayName.isNotBlank() &&
                    baseUrl.isNotBlank() &&
                    modelId.isNotBlank() &&
                    apiKey.isNotBlank()

                Button(
                    onClick = {
                        onSave(displayName, providerType, baseUrl, modelId, apiKey)
                    },
                    enabled = isValid,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.secondary,
                        contentColor = MaterialTheme.colorScheme.onSecondary
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("byok_save_model_button")
                ) {
                    Text(if (initialConfig == null) "حفظ وتفعيل النموذج" else "حفظ التعديلات")
                }
            }
        }
    }
}

@Composable
private fun ProviderTypeSegment(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        shape = RoundedCornerShape(9.dp),
        border = if (selected) {
            BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f))
        } else {
            null
        },
        modifier = modifier
            .clip(RoundedCornerShape(9.dp))
            .clickable(onClick = onClick)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
            ),
            color = if (selected) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)
        )
    }
}
