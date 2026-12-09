package com.example.data.local

import android.content.Context
import android.util.Base64
import android.util.Log
import com.example.data.model.AiModelOption
import com.example.data.model.AiProviderType
import com.example.data.model.BuiltInAiModels
import com.example.data.model.CustomAiModelConfig
import com.example.security.CryptoManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

private const val TAG = "AiModelStore"
private const val PREFS_NAME = "rafiq_ai_models_secure_v1"
private const val KEY_CUSTOM_MODELS_ENC = "custom_models_encrypted_blob"
private const val KEY_ACTIVE_MODEL_ID = "active_ai_model_id"

/**
 * Hardware-keystore AES-256-GCM encrypted store for user-supplied BYOK AI models/keys
 * and the currently selected AI model across the entire app (UI + WorkManager workers).
 */
class AiModelStore private constructor(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val lock = Any()

    private val _customModels = MutableStateFlow<List<CustomAiModelConfig>>(loadCustomModels())
    val customModels: StateFlow<List<CustomAiModelConfig>> = _customModels.asStateFlow()

    private val _availableModels = MutableStateFlow<List<AiModelOption>>(
        mergeModels(_customModels.value)
    )
    val availableModels: StateFlow<List<AiModelOption>> = _availableModels.asStateFlow()

    private val _activeModelId = MutableStateFlow(resolveInitialActiveId(_availableModels.value))
    val activeModelId: StateFlow<String> = _activeModelId.asStateFlow()

    private val _activeModel = MutableStateFlow(
        resolveActiveOption(_activeModelId.value, _availableModels.value)
    )
    val activeModel: StateFlow<AiModelOption> = _activeModel.asStateFlow()

    fun getActiveModelSnapshot(): AiModelOption {
        return synchronized(lock) {
            resolveActiveOption(_activeModelId.value, _availableModels.value)
        }
    }

    fun selectActiveModel(modelId: String) {
        synchronized(lock) {
            val valid = _availableModels.value.any { it.id == modelId }
            val resolvedId = if (valid) modelId else BuiltInAiModels.DEFAULT_PRO_ID
            prefs.edit().putString(KEY_ACTIVE_MODEL_ID, resolvedId).apply()
            _activeModelId.value = resolvedId
            _activeModel.value = resolveActiveOption(resolvedId, _availableModels.value)
        }
    }

    fun saveCustomModel(
        existingId: String? = null,
        displayName: String,
        providerType: AiProviderType,
        baseUrl: String,
        modelId: String,
        apiKey: String,
        activateAfterSave: Boolean = true
    ): CustomAiModelConfig {
        val normalizedProvider = if (providerType == AiProviderType.FIREBASE_BUILTIN) {
            AiProviderType.GOOGLE_GEMINI
        } else {
            providerType
        }
        val cleanBase = baseUrl.trim().ifBlank { normalizedProvider.defaultBaseUrl }
        val config = CustomAiModelConfig(
            id = existingId?.takeIf { it.isNotBlank() } ?: "custom_${UUID.randomUUID()}",
            displayName = displayName.trim(),
            providerType = normalizedProvider,
            baseUrl = cleanBase,
            modelId = modelId.trim(),
            apiKey = apiKey.trim()
        )

        synchronized(lock) {
            val updatedList = _customModels.value
                .filterNot { it.id == config.id }
                .plus(config)
            persistCustomModelsLocked(updatedList)
            if (activateAfterSave) {
                prefs.edit().putString(KEY_ACTIVE_MODEL_ID, config.id).apply()
                _activeModelId.value = config.id
            }
            refreshDerivedFlowsLocked()
        }
        return config
    }

    fun deleteCustomModel(modelId: String) {
        synchronized(lock) {
            val updatedList = _customModels.value.filterNot { it.id == modelId }
            persistCustomModelsLocked(updatedList)
            if (_activeModelId.value == modelId) {
                prefs.edit().putString(KEY_ACTIVE_MODEL_ID, BuiltInAiModels.DEFAULT_PRO_ID).apply()
                _activeModelId.value = BuiltInAiModels.DEFAULT_PRO_ID
            }
            refreshDerivedFlowsLocked()
        }
    }

    private fun refreshDerivedFlowsLocked() {
        val merged = mergeModels(_customModels.value)
        _availableModels.value = merged
        val resolvedId = if (merged.any { it.id == _activeModelId.value }) {
            _activeModelId.value
        } else {
            BuiltInAiModels.DEFAULT_PRO_ID
        }
        _activeModelId.value = resolvedId
        _activeModel.value = resolveActiveOption(resolvedId, merged)
    }

    private fun mergeModels(custom: List<CustomAiModelConfig>): List<AiModelOption> {
        val customOptions = custom.map { item ->
            AiModelOption(
                id = item.id,
                displayName = item.displayName,
                subtitle = "${item.providerType.labelAr} • ${item.modelId}",
                providerType = item.providerType,
                baseUrl = item.baseUrl,
                modelId = item.modelId,
                apiKey = item.apiKey,
                isCustom = true
            )
        }
        return BuiltInAiModels.defaults + customOptions
    }

    private fun resolveInitialActiveId(available: List<AiModelOption>): String {
        val saved = prefs.getString(KEY_ACTIVE_MODEL_ID, BuiltInAiModels.DEFAULT_PRO_ID)
            ?: BuiltInAiModels.DEFAULT_PRO_ID
        return if (available.any { it.id == saved }) saved else BuiltInAiModels.DEFAULT_PRO_ID
    }

    private fun resolveActiveOption(id: String, available: List<AiModelOption>): AiModelOption {
        return available.firstOrNull { it.id == id } ?: BuiltInAiModels.defaults.first()
    }

    private fun loadCustomModels(): List<CustomAiModelConfig> {
        val encoded = prefs.getString(KEY_CUSTOM_MODELS_ENC, null) ?: return emptyList()
        return runCatching {
            val encryptedBlob = Base64.decode(encoded, Base64.NO_WRAP)
            val jsonPlain = String(CryptoManager.decryptLocalBytes(encryptedBlob), Charsets.UTF_8)
            val arr = JSONArray(jsonPlain)
            (0 until arr.length()).mapNotNull { idx ->
                val obj = arr.optJSONObject(idx) ?: return@mapNotNull null
                val id = obj.optString("id").trim()
                val displayName = obj.optString("displayName").trim()
                val modelId = obj.optString("modelId").trim()
                val apiKey = obj.optString("apiKey").trim()
                if (id.isEmpty() || displayName.isEmpty() || modelId.isEmpty() || apiKey.isEmpty()) {
                    return@mapNotNull null
                }
                val provider = AiProviderType.fromRaw(obj.optString("providerType"))
                val baseUrl = obj.optString("baseUrl").trim().ifBlank { provider.defaultBaseUrl }
                CustomAiModelConfig(
                    id = id,
                    displayName = displayName,
                    providerType = provider,
                    baseUrl = baseUrl,
                    modelId = modelId,
                    apiKey = apiKey
                )
            }
        }.onFailure { err ->
            Log.w(TAG, "Failed to decrypt stored BYOK models", err)
        }.getOrDefault(emptyList())
    }

    private fun persistCustomModelsLocked(list: List<CustomAiModelConfig>) {
        val arr = JSONArray()
        list.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("displayName", item.displayName)
                    put("providerType", item.providerType.name)
                    put("baseUrl", item.baseUrl)
                    put("modelId", item.modelId)
                    put("apiKey", item.apiKey)
                }
            )
        }
        val plainBytes = arr.toString().toByteArray(Charsets.UTF_8)
        val encryptedBlob = CryptoManager.encryptLocalBytes(plainBytes)
        val encoded = Base64.encodeToString(encryptedBlob, Base64.NO_WRAP)
        prefs.edit().putString(KEY_CUSTOM_MODELS_ENC, encoded).commit()
        _customModels.value = list
    }

    companion object {
        @Volatile
        private var instance: AiModelStore? = null

        fun getInstance(context: Context): AiModelStore {
            return instance ?: synchronized(this) {
                instance ?: AiModelStore(context.applicationContext).also { instance = it }
            }
        }
    }
}
