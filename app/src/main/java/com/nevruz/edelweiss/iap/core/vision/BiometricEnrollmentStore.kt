package com.nevruz.edelweiss.iap.core.vision

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Stores only numeric eye-texture and face-pose descriptors. Captured bitmaps
 * are processed in memory and must be recycled by the caller.
 */
class BiometricEnrollmentStore(context: Context) {
    private val file = File(context.applicationContext.filesDir, "iap_biometric_samples.bin")
    @Volatile private var cachedFacePoseDescriptors: List<FloatArray>? = null

    @Synchronized
    fun irisCount(eyeSide: Int): Int = load().optJSONArray(eyeKey(eyeSide))?.length() ?: 0

    @Synchronized
    fun facePoseCount(bucket: String): Int =
        load().optJSONObject("facePoses")?.optJSONArray(bucket)?.length() ?: 0

    @Synchronized
    fun neutralPose(): Pair<Float, Float>? {
        val pose = load().optJSONObject("neutralPose") ?: return null
        val yaw = pose.optDouble("yaw", Double.NaN).toFloat()
        val pitch = pose.optDouble("pitch", Double.NaN).toFloat()
        return if (yaw.isFinite() && pitch.isFinite()) yaw to pitch else null
    }

    @Synchronized
    fun facePoseDescriptors(): List<FloatArray> {
        cachedFacePoseDescriptors?.let { return it }
        val poses = load().optJSONObject("facePoses") ?: return emptyList()
        val descriptors = mutableListOf<FloatArray>()
        for (bucket in FACE_POSE_BUCKETS) {
            val samples = poses.optJSONArray(bucket) ?: continue
            for (index in 0 until samples.length()) {
                val array = samples.optJSONArray(index) ?: continue
                if (array.length() != FaceShapeDescriptor.FEATURE_SIZE) continue
                val vector = FloatArray(array.length()) { i ->
                    array.optDouble(i, Double.NaN).toFloat()
                }
                if (vector.all { it.isFinite() }) descriptors += vector
            }
        }
        cachedFacePoseDescriptors = descriptors
        return descriptors
    }

    @Synchronized
    fun hasFacePoseProfile(): Boolean = facePoseDescriptors().isNotEmpty()

    @Synchronized
    fun saveNeutralPose(yaw: Float, pitch: Float) {
        require(yaw.isFinite() && pitch.isFinite())
        val json = load()
        json.put("neutralPose", JSONObject().put("yaw", yaw.toDouble()).put("pitch", pitch.toDouble()))
        save(json)
    }

    @Synchronized
    fun addIrisDescriptors(descriptors: List<IrisTextureDescriptor>): Pair<Int, Int> {
        val json = load()
        for (descriptor in descriptors) {
            if (descriptor.eyeSide !in 0..1 ||
                descriptor.vector.size != IrisTextureEngine.FEATURE_SIZE ||
                descriptor.vector.any { !it.isFinite() } ||
                descriptor.textureQuality < MIN_TEXTURE_QUALITY
            ) continue
            val key = eyeKey(descriptor.eyeSide)
            val array = json.optJSONArray(key) ?: JSONArray().also { json.put(key, it) }
            if (array.length() < REQUIRED_IRIS_SAMPLES) {
                var duplicate = false
                for (index in 0 until array.length()) {
                    val previous = array.optJSONArray(index) ?: continue
                    if (previous.length() != descriptor.vector.size) continue
                    var squaredDistance = 0.0
                    for (i in descriptor.vector.indices) {
                        val delta = descriptor.vector[i].toDouble() - previous.optDouble(i, Double.NaN)
                        if (!delta.isFinite()) {
                            squaredDistance = Double.POSITIVE_INFINITY
                            break
                        }
                        squaredDistance += delta * delta
                    }
                    if (kotlin.math.sqrt(squaredDistance / descriptor.vector.size) < MIN_IRIS_SAMPLE_DISTANCE) {
                        duplicate = true
                        break
                    }
                }
                if (!duplicate) array.put(descriptor.vector.toJson())
            }
        }
        save(json)
        return irisCount(0) to irisCount(1)
    }

    @Synchronized
    fun addFacePoseSample(bucket: String, vector: FloatArray): Int {
        require(bucket in FACE_POSE_BUCKETS)
        if (vector.size != FaceShapeDescriptor.FEATURE_SIZE || vector.any { !it.isFinite() }) {
            return facePoseCount(bucket)
        }
        val json = load()
        val poses = json.optJSONObject("facePoses") ?: JSONObject().also { json.put("facePoses", it) }
        val samples = poses.optJSONArray(bucket) ?: JSONArray().also { poses.put(bucket, it) }
        if (samples.length() < REQUIRED_POSE_SAMPLES) {
            for (index in 0 until samples.length()) {
                val existingJson = samples.optJSONArray(index) ?: continue
                if (existingJson.length() != vector.size) continue
                var squaredDistance = 0.0
                for (i in vector.indices) {
                    val delta = vector[i].toDouble() - existingJson.optDouble(i, Double.NaN)
                    if (!delta.isFinite()) {
                        squaredDistance = Double.POSITIVE_INFINITY
                        break
                    }
                    squaredDistance += delta * delta
                }
                val rmsDistance = kotlin.math.sqrt(squaredDistance / vector.size).toFloat()
                if (rmsDistance < MIN_FACE_SAMPLE_DISTANCE) return samples.length()
            }
            samples.put(vector.toJson())
            save(json)
            cachedFacePoseDescriptors = null
        }
        return facePoseCount(bucket)
    }

    @Synchronized
    fun clear() {
        cachedFacePoseDescriptors = null
        file.delete()
    }

    private fun load(): JSONObject {
        if (!file.exists()) return JSONObject()
        return runCatching {
            val bytes = file.readBytes()
            require(bytes.size > IV_LENGTH + 1)
            val ivLength = bytes[0].toInt() and 0xFF
            require(ivLength == IV_LENGTH && bytes.size > ivLength + 1)
            val iv = bytes.copyOfRange(1, 1 + ivLength)
            val ciphertext = bytes.copyOfRange(1 + ivLength, bytes.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(TAG_BITS, iv))
            val json = JSONObject(String(cipher.doFinal(ciphertext), Charsets.UTF_8))
            val version = json.optInt("version")
            if (version != FORMAT_VERSION) JSONObject() else json
        }.getOrElse {
            file.delete()
            JSONObject()
        }
    }

    private fun save(json: JSONObject) {
        json.put("version", FORMAT_VERSION)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val ciphertext = cipher.doFinal(json.toString().toByteArray(Charsets.UTF_8))
        val temp = File(file.parentFile, file.name + ".tmp")
        temp.outputStream().use { output ->
            output.write(byteArrayOf(cipher.iv.size.toByte()))
            output.write(cipher.iv)
            output.write(ciphertext)
            output.flush()
        }
        try {
            Files.move(
                temp.toPath(),
                file.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE
            )
        } catch (error: Exception) {
            temp.delete()
            throw IllegalStateException("Biyometrik örnekler güvenli biçimde kaydedilemedi.", error)
        }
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

    private fun eyeKey(side: Int) = if (side == 0) "leftIris" else "rightIris"

    private fun FloatArray.toJson(): JSONArray = JSONArray().also { array ->
        forEach { array.put(it.toDouble()) }
    }

    companion object {
        const val REQUIRED_IRIS_SAMPLES = 5
        // Three distinct frames for five canonical poses: 15 samples instead of 45.
        const val REQUIRED_POSE_SAMPLES = 3
        const val MIN_TEXTURE_QUALITY = 0.12f
        const val MIN_FACE_SAMPLE_DISTANCE = 0.0001f
        const val MIN_IRIS_SAMPLE_DISTANCE = 0.0001
        const val FORMAT_VERSION = 1
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "iap.biometric.samples.aes.v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_LENGTH = 12
        const val TAG_BITS = 128
        // Canonical poses cover frontal, horizontal and vertical head movement.
        // Older diagonal samples remain encrypted on disk but are no longer required.
        val FACE_POSE_BUCKETS = listOf(
            "front", "yaw_negative", "yaw_positive", "pitch_negative", "pitch_positive"
        )
    }
}
