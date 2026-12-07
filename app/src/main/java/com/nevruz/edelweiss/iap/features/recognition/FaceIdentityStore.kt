package com.nevruz.edelweiss.iap.features.recognition

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlin.math.sqrt

/** Stores only the normalized numeric embedding, encrypted with an Android Keystore AES-GCM key. */
class FaceIdentityStore(context: Context) {
    private val file = context.applicationContext.getFileStreamPath("iap_identity.bin")
    private val alias = "iap.face.identity.aes.v1"

    fun save(embedding: FloatArray) {
        require(embedding.isNotEmpty() && embedding.all { it.isFinite() })
        val bytes = ByteArrayOutputStream().use { output ->
            DataOutputStream(output).use { data ->
                data.writeInt(embedding.size)
                embedding.forEach(data::writeFloat)
            }
            output.toByteArray()
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val encrypted = cipher.doFinal(bytes)
        file.outputStream().use { stream ->
            stream.write(cipher.iv.size)
            stream.write(cipher.iv)
            stream.write(encrypted)
        }
    }

    fun load(): FloatArray? {
        if (!file.exists()) return null
        return try {
            val packed = file.readBytes()
            val ivSize = packed.firstOrNull()?.toInt()?.and(0xFF) ?: return null
            if (ivSize !in 12..16 || packed.size <= 1 + ivSize) return null
            val iv = packed.copyOfRange(1, 1 + ivSize)
            val encrypted = packed.copyOfRange(1 + ivSize, packed.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            val plain = cipher.doFinal(encrypted)
            DataInputStream(ByteArrayInputStream(plain)).use { data ->
                val count = data.readInt()
                if (count !in 1..1024) return null
                FloatArray(count) { data.readFloat() }.takeIf { values ->
                    values.all { it.isFinite() }
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    fun clear() {
        if (file.exists()) file.delete()
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(alias, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                alias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    companion object {
        fun cosineSimilarity(a: FloatArray, b: FloatArray): Float? {
            if (a.isEmpty() || a.size != b.size) return null
            var dot = 0.0
            var aa = 0.0
            var bb = 0.0
            for (i in a.indices) {
                if (!a[i].isFinite() || !b[i].isFinite()) return null
                dot += a[i] * b[i]
                aa += a[i] * a[i]
                bb += b[i] * b[i]
            }
            if (aa <= 1e-12 || bb <= 1e-12) return null
            return (dot / (sqrt(aa) * sqrt(bb))).toFloat().coerceIn(-1f, 1f)
        }

        /** Conservative starter thresholds; must be calibrated with real-device samples. */
        fun classify(score: Float?): IdentityState = when {
            score == null -> IdentityState.UNKNOWN
            score >= 0.70f -> IdentityState.USER
            score < 0.55f -> IdentityState.STRANGER
            else -> IdentityState.UNKNOWN
        }

        fun averageNormalized(samples: List<FloatArray>): FloatArray {
            require(samples.isNotEmpty())
            val size = samples.first().size
            require(samples.all { it.size == size })
            val mean = FloatArray(size)
            samples.forEach { vector ->
                for (i in 0 until size) mean[i] += vector[i] / samples.size
            }
            var norm = 0.0
            mean.forEach { norm += it * it }
            val length = sqrt(norm).toFloat()
            require(length > 1e-8f)
            for (i in mean.indices) mean[i] /= length
            return mean
        }
    }
}
