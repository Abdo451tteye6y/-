package com.example.data.local

import android.content.Context
import com.example.security.CryptoManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Stores curriculum PDFs and temporary audio files encrypted at rest on-device
 * using hardware-backed Android Keystore AES-256-GCM encryption.
 */
class LocalFileVault(context: Context) {
    private val vaultDir = File(context.applicationContext.filesDir, "encrypted_vault").apply {
        if (!exists()) mkdirs()
    }

    suspend fun saveEncryptedBytes(cacheKey: String, plainBytes: ByteArray): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val safeName = sanitizeKey(cacheKey)
                val encrypted = CryptoManager.encryptLocalBytes(plainBytes)
                File(vaultDir, "$safeName.enc").writeBytes(encrypted)
            }
        }

    suspend fun readDecryptedBytes(cacheKey: String): ByteArray? =
        withContext(Dispatchers.IO) {
            val safeName = sanitizeKey(cacheKey)
            val file = File(vaultDir, "$safeName.enc")
            if (!file.exists()) return@withContext null
            runCatching {
                CryptoManager.decryptLocalBytes(file.readBytes())
            }.getOrNull()
        }

    suspend fun deleteFile(cacheKey: String) = withContext(Dispatchers.IO) {
        val safeName = sanitizeKey(cacheKey)
        File(vaultDir, "$safeName.enc").delete()
    }

    fun exists(cacheKey: String): Boolean {
        val safeName = sanitizeKey(cacheKey)
        return File(vaultDir, "$safeName.enc").exists()
    }

    private fun sanitizeKey(key: String): String =
        key.replace(Regex("[^a-zA-Z0-9_\\-.]"), "_").take(120)
}
