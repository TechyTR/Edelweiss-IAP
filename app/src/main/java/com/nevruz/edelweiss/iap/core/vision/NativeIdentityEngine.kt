package com.nevruz.edelweiss.iap.core.vision

import android.os.SystemClock
import kotlin.math.sqrt

data class IdentityEvaluation(
    val decision: Int,
    val leftDecision: Int,
    val rightDecision: Int,
    val state: Int,
    val leftSimilarity: Float?,
    val rightSimilarity: Float?,
    val learned: Boolean,
    val learningElapsedMs: Long?,
    val faceContinuity: Boolean = false,
    val faceGeometryChanged: Boolean = false,
    val frameContinuity: Boolean = false,
    val continuityAssisted: Boolean = false
)

/**
 * Keeps independent, persistent encrypted memory for the image-left and image-right eye.
 * Enrollment is explicit and uses multiple quality-qualified paired samples.
 * The current RGB descriptor is experimental, not a validated iris biometric.
 */
class NativeIdentityEngine(
    private val memoryStore: IdentityMemoryStore? = null
) : AutoCloseable {
    private val stateHandle = NativeBridge.identityEngineCreate(32)
    private var leftHandle = NativeBridge.identityEngineCreate(32)
    private var rightHandle = NativeBridge.identityEngineCreate(32)

    private var leftBase: FloatArray? = null
    private var rightBase: FloatArray? = null
    private var enrolledAtEpochMs: Long = 0L
    private val learnedPairs = mutableListOf<StoredLearningPair>()
    private var lastVerifiedFaceGeometry: FaceSupportGeometry? = null
    private var lastVerifiedFaceAtMs: Long = 0L
    // Volatile, session-only snapshots from the last directly verified USER frame.
    // They are used only for short-gap continuity, never persisted or learned from.
    private var lastVerifiedEyeFeatures: Map<Int, FloatArray> = emptyMap()
    private var lastVerifiedEyePositions: Map<Int, Pair<Float, Float>> = emptyMap()
    private var lastVerifiedEyeDiameters: Map<Int, Float> = emptyMap()
    private var lastVerifiedFrameAtMs: Long = 0L

    init {
        restorePersistentMemory()
    }

    var isEnrolled: Boolean = false
        private set
    var isCollectingEnrollment: Boolean = false
        private set
    var enrollmentSampleCount: Int = 0
        private set

    private val leftEnrollmentSamples = mutableListOf<FloatArray>()
    private val rightEnrollmentSamples = mutableListOf<FloatArray>()
    private var lastEnrollmentSampleAt = 0L

    @Synchronized
    fun beginEnrollment() {
        leftEnrollmentSamples.clear()
        rightEnrollmentSamples.clear()
        lastEnrollmentSampleAt = 0L
        enrollmentSampleCount = 0
        isCollectingEnrollment = true
    }

    /**
     * Adds a paired sample only when both eye ROIs and the face landmark
     * anchor are sufficiently detailed. Poor frames are skipped; collection
     * remains active so later, clearer frames can complete enrollment.
     */
    @Synchronized
    fun collectEnrollmentFrame(frame: IrisFrameResult): Int {
        if (!isCollectingEnrollment || frame.faceCount != 1 || frame.faceSupport == null) {
            return enrollmentSampleCount
        }
        val left = frame.eyes.firstOrNull { it.side == 0 } ?: return enrollmentSampleCount
        val right = frame.eyes.firstOrNull { it.side == 1 } ?: return enrollmentSampleCount
        if (!IrisCaptureQualityEvaluator.isEyeUsable(left) ||
            !IrisCaptureQualityEvaluator.isEyeUsable(right)
        ) return enrollmentSampleCount
        if (left.rgbFeature == null || right.rgbFeature == null) return enrollmentSampleCount

        val now = SystemClock.elapsedRealtime()
        if (lastEnrollmentSampleAt != 0L && now - lastEnrollmentSampleAt < ENROLLMENT_SAMPLE_INTERVAL_MS) {
            return enrollmentSampleCount
        }
        if (leftEnrollmentSamples.size >= MAX_ENROLLMENT_SAMPLES) return enrollmentSampleCount

        if (leftEnrollmentSamples.isNotEmpty()) {
            val leftDim = leftEnrollmentSamples.first().size
            val rightDim = rightEnrollmentSamples.first().size
            if (left.rgbFeature.size != leftDim || right.rgbFeature.size != rightDim) {
                return enrollmentSampleCount
            }
        }

        leftEnrollmentSamples += left.rgbFeature.copyOf()
        rightEnrollmentSamples += right.rgbFeature.copyOf()
        lastEnrollmentSampleAt = now
        enrollmentSampleCount = leftEnrollmentSamples.size
        return enrollmentSampleCount
    }

    /**
     * Finalizes enrollment from independent left/right sample means.
     * A stability check rejects highly inconsistent captures.
     */
    @Synchronized
    fun finishEnrollment(): Boolean {
        if (!isCollectingEnrollment || enrollmentSampleCount < REQUIRED_ENROLLMENT_SAMPLES) return false

        val leftMean = normalizedMean(leftEnrollmentSamples) ?: return false
        val rightMean = normalizedMean(rightEnrollmentSamples) ?: return false
        val leftStability = meanCosine(leftEnrollmentSamples, leftMean)
        val rightStability = meanCosine(rightEnrollmentSamples, rightMean)
        if (leftStability < MIN_ENROLLMENT_STABILITY ||
            rightStability < MIN_ENROLLMENT_STABILITY) return false

        val leftAccepted = NativeBridge.identityEngineEnroll(leftHandle, leftMean)
        val rightAccepted = NativeBridge.identityEngineEnroll(rightHandle, rightMean)
        if (!leftAccepted || !rightAccepted) {
            rebuildEyeMemories()
            return false
        }

        val previousLeftBase = leftBase
        val previousRightBase = rightBase
        val previousEnrolledAt = enrolledAtEpochMs
        val previousPairs = learnedPairs.toList()
        leftBase = leftMean.copyOf()
        rightBase = rightMean.copyOf()
        enrolledAtEpochMs = System.currentTimeMillis()
        learnedPairs.clear()
        val persisted = runCatching { persistMemory() }.isSuccess
        if (!persisted) {
            leftBase = previousLeftBase
            rightBase = previousRightBase
            enrolledAtEpochMs = previousEnrolledAt
            learnedPairs.clear()
            learnedPairs.addAll(previousPairs)
            rebuildEyeMemories()
            return false
        }

        isEnrolled = true
        isCollectingEnrollment = false
        leftEnrollmentSamples.clear()
        rightEnrollmentSamples.clear()
        enrollmentSampleCount = 0
        return true
    }

    @Synchronized
    fun cancelEnrollment() {
        isCollectingEnrollment = false
        leftEnrollmentSamples.clear()
        rightEnrollmentSamples.clear()
        enrollmentSampleCount = 0
    }

    @Synchronized
    fun evaluate(frame: IrisFrameResult, environmentCode: Int = 0): IdentityEvaluation {
        if (stateHandle == 0L) return IdentityEvaluation(
            DECISION_UNKNOWN, DECISION_UNKNOWN, DECISION_UNKNOWN, STATE_IDLE, null, null, false, null
        )

        val left = frame.eyes.firstOrNull { it.side == 0 }
        val right = frame.eyes.firstOrNull { it.side == 1 }
        // An eye whose pupil is not directed at the screen cannot by itself
        // establish identity (user or stranger). Treat it as unavailable.
        val leftGazeOk = left?.gazeOnScreen == true
        val rightGazeOk = right?.gazeOnScreen == true
        val leftFeature = if (leftGazeOk) left?.rgbFeature else null
        val rightFeature = if (rightGazeOk) right?.rgbFeature else null

        val leftSimilarity = if (isEnrolled && leftFeature != null && leftHandle != 0L) {
            NativeBridge.identityEngineSimilarity(leftHandle, leftFeature).takeIf { it.isFinite() && it >= -1f }
        } else null
        val rightSimilarity = if (isEnrolled && rightFeature != null && rightHandle != 0L) {
            NativeBridge.identityEngineSimilarity(rightHandle, rightFeature).takeIf { it.isFinite() && it >= -1f }
        } else null

        val output = NativeBridge.identityEngineEvaluate(
            stateHandle,
            SystemClock.elapsedRealtime(),
            frame.faceCount,
            environmentCode,
            left != null && leftSimilarity != null,
            left?.x ?: 0f,
            left?.y ?: 0f,
            (left?.diameterPx ?: 0f) / frame.frameWidth.coerceAtLeast(1),
            (left?.diameterPx ?: 0f) / frame.frameHeight.coerceAtLeast(1),
            left?.qualityScore ?: 0f,
            leftSimilarity ?: 0f,
            right != null && rightSimilarity != null,
            right?.x ?: 0f,
            right?.y ?: 0f,
            (right?.diameterPx ?: 0f) / frame.frameWidth.coerceAtLeast(1),
            (right?.diameterPx ?: 0f) / frame.frameHeight.coerceAtLeast(1),
            right?.qualityScore ?: 0f,
            rightSimilarity ?: 0f
        )

        // If a full enrolled-owner face is visible and clearly differs from
        // the enrolled owner, do not accept an eye-only USER match. Partial or
        // missing faces never block (stranger/partial-face cases).
        var decision = output.getOrNull(0) ?: DECISION_UNKNOWN
        if (decision == DECISION_USER && frame.faceCount == 1 && frame.faceSupport != null &&
            lastVerifiedFaceGeometry != null && !lastVerifiedFaceGeometry!!.resembles(frame.faceSupport)
        ) {
            decision = DECISION_UNKNOWN
        }
        var learned = false
        var learningElapsedMs: Long? = null
        // Learning is restricted to paired USER decisions in the home context.
        // A predicted STRANGER/UNKNOWN sample is never added to the user profile.
        if (decision == DECISION_USER && environmentCode == 0 &&
            leftFeature != null && rightFeature != null &&
            left != null && right != null &&
            leftGazeOk && rightGazeOk &&
            left.qualityScore >= LEARNING_QUALITY_MIN &&
            right.qualityScore >= LEARNING_QUALITY_MIN
        ) {
            val now = SystemClock.elapsedRealtime()
            val learnedLeft = NativeBridge.identityEngineLearn(
                leftHandle, now, leftFeature, left.qualityScore, environmentCode
            )
            val learnedRight = NativeBridge.identityEngineLearn(
                rightHandle, now, rightFeature, right.qualityScore, environmentCode
            )
            if (learnedLeft && learnedRight) {
                val pair = StoredLearningPair(
                    runtimeTimestampMs = now,
                    createdAtEpochMs = System.currentTimeMillis(),
                    left = leftFeature.copyOf(),
                    right = rightFeature.copyOf()
                )
                val previousPairs = learnedPairs.toList()
                learnedPairs += pair
                val exceededCapacity = learnedPairs.size > MAX_LEARNED_PAIRS
                while (learnedPairs.size > MAX_LEARNED_PAIRS) learnedPairs.removeAt(0)
                val rebuilt = !exceededCapacity || rebuildEyeMemories()
                val saved = rebuilt && runCatching { persistMemory() }.isSuccess
                if (saved) {
                    learned = true
                    learningElapsedMs = now
                } else {
                    learnedPairs.clear()
                    learnedPairs.addAll(previousPairs)
                    rebuildEyeMemories()
                }
            } else {
                // Never leave a one-sided sample behind if the paired update failed.
                if (learnedLeft) NativeBridge.identityEngineRemoveLearned(leftHandle, now)
                if (learnedRight) NativeBridge.identityEngineRemoveLearned(rightHandle, now)
            }
        }

        val leftDecision = output.getOrNull(1) ?: DECISION_UNKNOWN
        val rightDecision = output.getOrNull(2) ?: DECISION_UNKNOWN
        val nowForTracking = SystemClock.elapsedRealtime()
        val directlyVerifiedUser = decision == DECISION_USER &&
            leftDecision == DECISION_USER && rightDecision == DECISION_USER

        if (directlyVerifiedUser) {
            lastVerifiedFaceGeometry = frame.faceSupport
            lastVerifiedFaceAtMs = nowForTracking
            lastVerifiedEyeFeatures = frame.eyes.mapNotNull { eye ->
                eye.rgbFeature?.let { eye.side to it.copyOf() }
            }.toMap()
            lastVerifiedEyePositions = frame.eyes.associate { it.side to (it.x to it.y) }
            lastVerifiedEyeDiameters = frame.eyes.associate { it.side to
                (it.diameterPx / frame.frameWidth.coerceAtLeast(1)) }
            lastVerifiedFrameAtMs = nowForTracking
        }

        if (frame.faceCount != 1) {
            lastVerifiedFaceGeometry = null
            lastVerifiedFaceAtMs = 0L
            lastVerifiedEyeFeatures = emptyMap()
            lastVerifiedEyePositions = emptyMap()
            lastVerifiedEyeDiameters = emptyMap()
            lastVerifiedFrameAtMs = 0L
        }

        val withinFaceWindow = nowForTracking - lastVerifiedFaceAtMs in 0L..FACE_CONTINUITY_WINDOW_MS
        val noPairedEyeVerification = left == null || right == null
        val faceContinuity = frame.faceCount == 1 && !directlyVerifiedUser && noPairedEyeVerification &&
            withinFaceWindow && frame.faceSupport != null &&
            lastVerifiedFaceGeometry?.resembles(frame.faceSupport) == true
        val faceGeometryChanged = frame.faceCount == 1 && !directlyVerifiedUser && noPairedEyeVerification &&
            withinFaceWindow && frame.faceSupport != null &&
            lastVerifiedFaceGeometry?.resembles(frame.faceSupport) == false

        // Compare the current frame with the last directly verified USER frame.
        // A single visible eye is enough for continuity, but requires a strong
        // descriptor match and stable normalized position/size within a short window.
        val withinFrameWindow = lastVerifiedFrameAtMs != 0L &&
            nowForTracking - lastVerifiedFrameAtMs in 0L..FRAME_CONTINUITY_WINDOW_MS
        // Continuity may only promote to USER when the visible face is plausibly
        // the enrolled owner (or no enrolled face geometry was captured). A
        // partial/hidden face can never be confirmed as the owner, so it must
        // not be silently promoted via eye continuity alone.
        val frameContinuity = frame.faceCount == 1 && !directlyVerifiedUser && decision == DECISION_UNKNOWN &&
            withinFrameWindow && frame.eyes.any { eye ->
                val previous = lastVerifiedEyeFeatures[eye.side]
                val previousPosition = lastVerifiedEyePositions[eye.side]
                val previousDiameter = lastVerifiedEyeDiameters[eye.side]
                val currentFeature = eye.rgbFeature
                if (previous == null || previousPosition == null ||
                    previousDiameter == null || currentFeature == null
                ) {
                    false
                } else {
                    val featureSimilarity = cosineSimilarity(previous, currentFeature) ?: -1f
                    val positionDelta = kotlin.math.hypot(
                        eye.x - previousPosition.first,
                        eye.y - previousPosition.second
                    )
                    val diameter = eye.diameterPx / frame.frameWidth.coerceAtLeast(1)
                    featureSimilarity >= FRAME_CONTINUITY_MIN_SIMILARITY &&
                        positionDelta <= FRAME_CONTINUITY_MAX_POSITION_DELTA &&
                        kotlin.math.abs(diameter - previousDiameter) <= FRAME_CONTINUITY_MAX_DIAMETER_DELTA
                }
            }
        val continuityAssisted = frameContinuity || faceContinuity
        val effectiveDecision = if (continuityAssisted) DECISION_USER else decision

        return IdentityEvaluation(
            decision = effectiveDecision,
            leftDecision = leftDecision,
            rightDecision = rightDecision,
            state = output.getOrNull(3) ?: STATE_IDLE,
            leftSimilarity = leftSimilarity,
            rightSimilarity = rightSimilarity,
            learned = learned,
            learningElapsedMs = learningElapsedMs,
            faceContinuity = faceContinuity,
            faceGeometryChanged = faceGeometryChanged,
            frameContinuity = frameContinuity,
            continuityAssisted = continuityAssisted
        )
    }

    @Synchronized
    fun undoLearning(elapsedMs: Long): Boolean {
        if (elapsedMs <= 0L || leftHandle == 0L || rightHandle == 0L) return false
        val index = learnedPairs.indexOfFirst { it.runtimeTimestampMs == elapsedMs }
        if (index < 0) return false
        val removed = learnedPairs.removeAt(index)
        return runCatching {
            check(rebuildEyeMemories())
            persistMemory()
            true
        }.getOrElse {
            learnedPairs.add(index, removed)
            rebuildEyeMemories()
            false
        }
    }

    @Synchronized
    fun clearPersistentIdentity(): Boolean {
        learnedPairs.clear()
        leftBase = null
        rightBase = null
        enrolledAtEpochMs = 0L
        isEnrolled = false
        return runCatching {
            memoryStore?.clear()
            rebuildEyeMemories()
            true
        }.getOrDefault(false)
    }

    private fun restorePersistentMemory() {
        val snapshot = runCatching { memoryStore?.load() }.getOrNull() ?: return
        leftBase = snapshot.leftBase.copyOf()
        rightBase = snapshot.rightBase.copyOf()
        enrolledAtEpochMs = snapshot.enrolledAtEpochMs
        learnedPairs.clear()
        learnedPairs.addAll(snapshot.learnedPairs)
        if (rebuildEyeMemories()) {
            isEnrolled = true
        } else {
            learnedPairs.clear()
            leftBase = null
            rightBase = null
            memoryStore?.clear()
        }
    }

    private fun rebuildEyeMemories(): Boolean {
        if (leftHandle != 0L) NativeBridge.identityEngineDestroy(leftHandle)
        if (rightHandle != 0L) NativeBridge.identityEngineDestroy(rightHandle)
        leftHandle = NativeBridge.identityEngineCreate(32)
        rightHandle = NativeBridge.identityEngineCreate(32)
        val leftSeed = leftBase
        val rightSeed = rightBase
        if (leftSeed == null && rightSeed == null) return true
        if (leftSeed == null || rightSeed == null) return false
        if (!NativeBridge.identityEngineEnroll(leftHandle, leftSeed) ||
            !NativeBridge.identityEngineEnroll(rightHandle, rightSeed)
        ) return false
        for (pair in learnedPairs) {
            if (!NativeBridge.identityEngineEnroll(leftHandle, pair.left) ||
                !NativeBridge.identityEngineEnroll(rightHandle, pair.right)
            ) return false
        }
        return true
    }

    private fun persistMemory() {
        val left = leftBase ?: return
        val right = rightBase ?: return
        memoryStore?.save(
            IdentityMemorySnapshot(
                enrolledAtEpochMs = enrolledAtEpochMs,
                leftBase = left,
                rightBase = right,
                learnedPairs = learnedPairs.toList()
            )
        )
    }

    @Synchronized
    override fun close() {
        if (stateHandle != 0L) NativeBridge.identityEngineDestroy(stateHandle)
        if (leftHandle != 0L) NativeBridge.identityEngineDestroy(leftHandle)
        if (rightHandle != 0L) NativeBridge.identityEngineDestroy(rightHandle)
        cancelEnrollment()
    }

    private fun normalizedMean(samples: List<FloatArray>): FloatArray? {
        if (samples.isEmpty()) return null
        val dimension = samples.first().size
        if (dimension == 0 || samples.any { it.size != dimension }) return null
        val mean = FloatArray(dimension)
        samples.forEach { sample ->
            for (i in sample.indices) mean[i] += sample[i] / samples.size
        }
        var normSquared = 0.0
        mean.forEach { normSquared += it.toDouble() * it.toDouble() }
        if (normSquared <= 1e-12) return null
        val invNorm = (1.0 / sqrt(normSquared)).toFloat()
        for (i in mean.indices) mean[i] *= invNorm
        return mean
    }

    private fun meanCosine(samples: List<FloatArray>, prototype: FloatArray): Float {
        if (samples.isEmpty()) return 0f
        return samples.mapNotNull { vector ->
            cosineSimilarity(vector, prototype)
        }.average().toFloat()
    }

    private fun cosineSimilarity(a: FloatArray, b: FloatArray): Float? {
        if (a.size != b.size || a.isEmpty()) return null
        var dot = 0.0
        var na = 0.0
        var nb = 0.0
        for (i in a.indices) {
            dot += a[i].toDouble() * b[i]
            na += a[i].toDouble() * a[i]
            nb += b[i].toDouble() * b[i]
        }
        if (na <= 1e-12 || nb <= 1e-12) return null
        return (dot / (sqrt(na) * sqrt(nb))).toFloat()
    }

    companion object {
        const val DECISION_UNKNOWN = 0
        const val DECISION_USER = 1
        const val DECISION_STRANGER = 2

        private const val STATE_IDLE = 0
        private const val REQUIRED_ENROLLMENT_SAMPLES = 10
        private const val MAX_ENROLLMENT_SAMPLES = 30
        private const val ENROLLMENT_SAMPLE_INTERVAL_MS = 450L
                private const val LEARNING_QUALITY_MIN = 0.42f
        private const val MIN_ENROLLMENT_STABILITY = 0.70f
        private const val MAX_LEARNED_PAIRS = 31
        private const val FACE_CONTINUITY_WINDOW_MS = 2_000L
        private const val FRAME_CONTINUITY_WINDOW_MS = 1_200L
        private const val FRAME_CONTINUITY_MIN_SIMILARITY = 0.94f
        private const val FRAME_CONTINUITY_MAX_POSITION_DELTA = 0.10f
        private const val FRAME_CONTINUITY_MAX_DIAMETER_DELTA = 0.06f
    }
}
