package br.com.jarvis.hybrid

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import br.com.jarvis.ai.AIProvider

internal class CredentialStore(context: Context) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "ai-provider-v1"))

    fun read(): CloudConfiguration? = try {
        val encoded = file.readFully()
        require(encoded.size in 29..4096)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(create = false), GCMParameterSpec(128, encoded.copyOf(12)))
        val clear = cipher.doFinal(encoded, 12, encoded.size - 12)
        try {
            DataInputStream(ByteArrayInputStream(clear)).use { reader ->
                val provider = AIProvider.valueOf(reader.readUTF())
                val token = reader.readUTF()
                val history = reader.readBoolean()
                val memory = reader.readBoolean()
                val calls = reader.readInt()
                require(calls in 1..8)
                CloudConfiguration(provider, token, history, memory, calls)
            }
        } finally {
            clear.fill(0)
        }
    } catch (_: Exception) {
        null
    }

    fun write(settings: CloudConfiguration) {
        val payload = ByteArrayOutputStream()
        DataOutputStream(payload).use {
            it.writeUTF(settings.provider.name)
            it.writeUTF(settings.key)
            it.writeBoolean(settings.shareHistory)
            it.writeBoolean(settings.shareMemory)
            it.writeInt(settings.maxCalls)
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(create = true))
        val clear = payload.toByteArray()
        val encoded = try { cipher.iv + cipher.doFinal(clear) } finally { clear.fill(0) }
        val output = file.startWrite()
        try {
            output.write(encoded)
            file.finishWrite(output)
        } catch (error: java.io.IOException) {
            file.failWrite(output)
            throw error
        }
    }

    private fun key(create: Boolean): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        if (!create) throw java.security.KeyStoreException("Credential key unavailable")
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build())
            generateKey()
        }
    }

    private companion object {
        const val KEY_ALIAS = "jarvis-ai-provider-v1"
    }
}
