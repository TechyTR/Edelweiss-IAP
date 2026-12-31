package com.nevruz.edelweiss.iap.core.vision

import kotlin.math.abs

data class FacePoseTarget(
    val key: String,
    val label: String,
    val spokenInstruction: String
)

data class FacePoseCaptureResult(
    val accepted: Boolean,
    val target: FacePoseTarget,
    val count: Int,
    val message: String
)

/**
 * Guides capture into nine relative pose buckets. Angles are currently derived
 * from MediaPipe landmark proxies relative to the first accepted frontal pose;
 * thresholds require physical-device calibration before research claims.
 */
class FacePoseCaptureTracker(private val store: BiometricEnrollmentStore) {
    private val targets = listOf(
        FacePoseTarget("front", "Ön", "Başınızı düz ve karşıya bakacak şekilde tutun."),
        FacePoseTarget("yaw_negative", "Sağa", "Başınızı yavaşça sağa çevirin."),
        FacePoseTarget("yaw_positive", "Sola", "Başınızı yavaşça sola çevirin."),
        FacePoseTarget("pitch_negative", "Yukarı", "Başınızı hafifçe yukarı kaldırın."),
        FacePoseTarget("pitch_positive", "Aşağı", "Başınızı hafifçe aşağı indirin."),
        FacePoseTarget("diag_negative_negative", "Sağ + yukarı", "Başınızı hafifçe sağa ve yukarı çevirin."),
        FacePoseTarget("diag_negative_positive", "Sağ + aşağı", "Başınızı hafifçe sağa ve aşağı çevirin."),
        FacePoseTarget("diag_positive_negative", "Sol + yukarı", "Başınızı hafifçe sola ve yukarı çevirin."),
        FacePoseTarget("diag_positive_positive", "Sol + aşağı", "Başınızı hafifçe sola ve aşağı çevirin.")
    )

    private val cachedCounts = targets.associate { it.key to store.facePoseCount(it.key) }.toMutableMap()
    private var neutral = store.neutralPose()

    @Synchronized
    fun nextTarget(): FacePoseTarget? =
        targets.firstOrNull { (cachedCounts[it.key] ?: 0) < BiometricEnrollmentStore.REQUIRED_POSE_SAMPLES }

    @Synchronized
    fun counts(): Map<String, Int> = cachedCounts.toMap()

    @Synchronized
    fun isComplete(): Boolean = nextTarget() == null

    @Synchronized
    fun guidance(observation: FaceAttentionObservation?): String {
        val target = nextTarget() ?: return "Yüz açıları kaydı tamamlandı."
        if (observation == null) return "Yüzünüzü kameranın görüş alanına getirin."
        val baseline = neutral
        if (baseline == null) {
            return if (abs(observation.headYawProxy) <= YAW_THRESHOLD) {
                "Ön açı uygun. Başınızı sabit tutun."
            } else target.spokenInstruction
        }
        val bucket = classify(observation, baseline.first, baseline.second)
        return if (bucket == target.key) {
            "Açı uygun. Kıpırdamayın; otomatik çekim yapılıyor."
        } else {
            target.spokenInstruction
        }
    }

    @Synchronized
    fun record(
        observation: FaceAttentionObservation?,
        descriptor: FloatArray?
    ): FacePoseCaptureResult {
        val target = nextTarget()
            ?: return FacePoseCaptureResult(false, targets.last(), BiometricEnrollmentStore.REQUIRED_POSE_SAMPLES, "Yüz açıları kaydı tamamlandı.")
        if (observation == null || descriptor == null) {
            return FacePoseCaptureResult(false, target, store.facePoseCount(target.key), "Tek ve net bir yüz algılanmalı.")
        }
        if (descriptor.size != FaceShapeDescriptor.FEATURE_SIZE ||
            descriptor.any { !it.isFinite() }
        ) {
            return FacePoseCaptureResult(false, target, store.facePoseCount(target.key), "Yüz özellikleri yeterince net değil.")
        }

        var baseline = neutral
        if (baseline == null) {
            if (abs(observation.headYawProxy) > YAW_THRESHOLD) {
                return FacePoseCaptureResult(false, target, 0, "Önce yüzünüzü tam karşıya çevirin.")
            }
            store.saveNeutralPose(observation.headYawProxy, observation.headPitchProxy)
            baseline = observation.headYawProxy to observation.headPitchProxy
            neutral = baseline
        }

        val observedBucket = classify(observation, baseline.first, baseline.second)
        if (observedBucket != target.key) {
            return FacePoseCaptureResult(
                false,
                target,
                store.facePoseCount(target.key),
                "Beklenen açı: ${target.label}. ${target.spokenInstruction}"
            )
        }

        val previousCount = cachedCounts[target.key] ?: 0
        val count = store.addFacePoseSample(target.key, descriptor)
        if (count <= previousCount) {
            return FacePoseCaptureResult(
                accepted = false,
                target = target,
                count = previousCount,
                message = "Bu kare önceki örneğe çok benziyor. Başınızı küçük bir miktar farklı konumlandırıp yeniden çekin."
            )
        }
        cachedCounts[target.key] = count
        return FacePoseCaptureResult(
            accepted = true,
            target = target,
            count = count,
            message = "${target.label} açı örneği: $count/${BiometricEnrollmentStore.REQUIRED_POSE_SAMPLES}"
        )
    }

    private fun classify(
        observation: FaceAttentionObservation,
        neutralYaw: Float,
        neutralPitch: Float
    ): String {
        val yaw = observation.headYawProxy - neutralYaw
        val pitch = observation.headPitchProxy - neutralPitch
        val yawSide = when {
            yaw <= -YAW_THRESHOLD -> -1
            yaw >= YAW_THRESHOLD -> 1
            else -> 0
        }
        val pitchSide = when {
            pitch <= -PITCH_THRESHOLD -> -1
            pitch >= PITCH_THRESHOLD -> 1
            else -> 0
        }
        return when {
            yawSide == 0 && pitchSide == 0 -> "front"
            yawSide == -1 && pitchSide == 0 -> "yaw_negative"
            yawSide == 1 && pitchSide == 0 -> "yaw_positive"
            yawSide == 0 && pitchSide == -1 -> "pitch_negative"
            yawSide == 0 && pitchSide == 1 -> "pitch_positive"
            yawSide == -1 && pitchSide == -1 -> "diag_negative_negative"
            yawSide == -1 && pitchSide == 1 -> "diag_negative_positive"
            yawSide == 1 && pitchSide == -1 -> "diag_positive_negative"
            else -> "diag_positive_positive"
        }
    }

    companion object {
        private const val YAW_THRESHOLD = 0.065f
        private const val PITCH_THRESHOLD = 0.065f
    }
}
