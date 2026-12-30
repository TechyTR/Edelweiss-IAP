package com.nevruz.edelweiss.iap.core.vision

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class StoredLearningPair(
    val runtimeTimestampMs: Long,
    val createdAtEpochMs: Long,
    val left: FloatArray,
    val right: FloatArray
)

data class IdentityMemorySnapshot(
    val enrolledAtEpochMs: Long,
    val leftBase: FloatArray,
    val rightBase: FloatArray,
    val learnedPairs: List<StoredLearningPair>,
    val faceSamples: List<FloatArray> = emptyList()
)

/**
 * Encrypted, app-private biometric-template storage.
 *
 * Only compact numeric descriptors are stored; raw camera frames and face
 * images are never persisted. AES-GCM uses an Android Keystore key. The
 * in-memory sample set is bounded and expires after 30 days.
 */
class IdentityMemoryStore(context: Context) {
    private val appContext = context.applicationContext
    private val dataFile = File(appContext.filesDir, "iap_identity_memory.bin")
    private val tempFile = File(appContext.filesDir, "iap_identity_memory.tmp")

    @Synchronized
    fun load(): IdentityMemorySnapshot? {
        if (!dataFile.exists()) return null
        return try {
            val encrypted = dataFile.readBytes()
            require(encrypted.size > IV_LENGTH + 1)
            val ivLength = encrypted[0].toInt() and 0xFF
            require(ivLength == IV_LENGTH && encrypted.size > 1 + ivLength)
            val iv = encrypted.copyOfRange(1, 1 + ivLength)
            val ciphertext = encrypted.copyOfRange(1 + ivLength, encrypted.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(TAG_BITS, iv))
            val json = JSONObject(String(cipher.doFinal(ciphertext), Charsets.UTF_8))
            val storedVersion = json.optInt("version")
            if (storedVersion !in 1..FORMAT_VERSION) return null

            val leftBase = json.floatArray("leftBase") ?: return null
            val rightBase = json.floatArray("rightBase") ?: return null
            if (!validVector(leftBase) || !validVector(rightBase) || leftBase.size != rightBase.size) {
                return null
            }

            val now = System.currentTimeMillis()
            val cutoff = now - MAX_AGE_MS
            val pairs = mutableListOf<StoredLearningPair>()
            val samples = json.optJSONArray("learnedPairs") ?: JSONArray()
            for (index in 0 until samples.length()) {
                val item = samples.optJSONObject(index) ?: continue
                val created = item.optLong("createdAtEpochMs", 0L)
                if (created < cutoff || created > now + FUTURE_CLOCK_TOLERANCE_MS) continue
                val left = item.floatArray("left") ?: continue
                val right = item.floatArray("right") ?: continue
                if (!validVector(left) || !validVector(right) ||
                    left.size != leftBase.size || right.size != rightBase.size
                ) continue
                pairs += StoredLearningPair(
                    runtimeTimestampMs = item.optLong("runtimeTimestampMs"),
                    createdAtEpochMs = created,
                    left = left,
                    right = right
                )
            }
            val faceSamples = mutableListOf<FloatArray>()
            val storedFaceSamples = json.optJSONArray("faceSamples") ?: JSONArray()
            for (index in 0 until storedFaceSamples.length()) {
                val item = storedFaceSamples.optJSONObject(index) ?: continue
                val vector = item.floatArray("vector", MAX_FACE_FEATURE_DIMENSION) ?: continue
                if (validVector(vector, MAX_FACE_FEATURE_DIMENSION) &&
                    vector.size == FaceShapeDescriptor.FEATURE_SIZE &&
                    (faceSamples.isEmpty() || vector.size == faceSamples.first().size)
                ) faceSamples += vector
            }
            val snapshot = IdentityMemorySnapshot(
                enrolledAtEpochMs = json.optLong("enrolledAtEpochMs", now),
                leftBase = leftBase,
                rightBase = rightBase,
                learnedPairs = pairs.takeLast(MAX_LEARNED_PAIRS),
                faceSamples = faceSamples.takeLast(MAX_FACE_SAMPLES)
            )
            // Rewrite after load to prune expired, invalid or excess samples.
            save(snapshot)
            snapshot
        } catch (_: Exception) {
            // Fail closed: an unreadable or invalid encrypted profile is not used.
            clear()
            null
        }
    }

    @Synchronized
    fun save(snapshot: IdentityMemorySnapshot) {
        require(validVector(snapshot.leftBase) && validVector(snapshot.rightBase))
        require(snapshot.leftBase.size == snapshot.rightBase.size)
        val now = System.currentTimeMillis()
        val retained = snapshot.learnedPairs
            .filter {
                it.createdAtEpochMs >= now - MAX_AGE_MS &&
                    it.createdAtEpochMs <= now + FUTURE_CLOCK_TOLERANCE_MS &&
                    validVector(it.left) && validVector(it.right) &&
                    it.left.size == snapshot.leftBase.size &&
                    it.right.size == snapshot.rightBase.size
            }
            .takeLast(MAX_LEARNED_PAIRS)

        val samples = JSONArray()
        retained.forEach { pair ->
            samples.put(
                JSONObject()
                    .put("runtimeTimestampMs", pair.runtimeTimestampMs)
                    .put("createdAtEpochMs", pair.createdAtEpochMs)
                    .put("left", pair.left.toJson())
                    .put("right", pair.right.toJson())
            )
        }
        val faceSamples = JSONArray()
        snapshot.faceSamples
            .filter { validVector(it, MAX_FACE_FEATURE_DIMENSION) && it.size == FaceShapeDescriptor.FEATURE_SIZE }
            .takeLast(MAX_FACE_SAMPLES).forEach { vector ->
            faceSamples.put(JSONObject().put("vector", vector.toJson()))
        }
        val json = JSONObject()
            .put("version", FORMAT_VERSION)
            .put("enrolledAtEpochMs", snapshot.enrolledAtEpochMs)
            .put("leftBase", snapshot.leftBase.toJson())
            .put("rightBase", snapshot.rightBase.toJson())
            .put("learnedPairs", samples)
            .put("faceSamples", faceSamples)
            .toString()
            .toByteArray(Charsets.UTF_8)

        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(json)
        FileOutputStream(tempFile).use { output ->
            output.write(byteArrayOf(iv.size.toByte()))
            output.write(iv)
            output.write(ciphertext)
            output.fd.sync()
        }
        try {
            Files.move(
                tempFile.toPath(),
                dataFile.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE
            )
        } catch (error: Exception) {
            tempFile.delete()
            throw IllegalStateException("Could not atomically commit encrypted identity memory", error)
        }
    }

    @Synchronized
    fun clear() {
        tempFile.delete()
        dataFile.delete()
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    private fun JSONObject.floatArray(
        key: String,
        maxDimension: Int = MAX_FEATURE_DIMENSION
    ): FloatArray? {
        val array = optJSONArray(key) ?: return null
        if (array.length() !in 1..maxDimension) return null
        return FloatArray(array.length()) { index ->
            array.optDouble(index, Double.NaN).toFloat()
        }.takeIf { validVector(it, maxDimension) }
    }

    private fun FloatArray.toJson(): JSONArray = JSONArray().also { array ->
        forEach { array.put(it.toDouble()) }
    }

    private fun validVector(
        vector: FloatArray,
        maxDimension: Int = MAX_FEATURE_DIMENSION
    ): Boolean =
        vector.isNotEmpty() && vector.size <= maxDimension &&
            vector.all { it.isFinite() }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "iap.identity.memory.aes.v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val IV_LENGTH = 12
        private const val TAG_BITS = 128
        private const val FORMAT_VERSION = 3
        private const val MAX_FEATURE_DIMENSION = 512
        private const val MAX_FACE_FEATURE_DIMENSION = 2048
        private const val MAX_LEARNED_PAIRS = 31
        private const val MAX_FACE_SAMPLES = 31
        private const val MAX_AGE_MS = 30L * 24L * 60L * 60L * 1000L
        private const val FUTURE_CLOCK_TOLERANCE_MS = 5L * 60L * 1000L
    }
}
