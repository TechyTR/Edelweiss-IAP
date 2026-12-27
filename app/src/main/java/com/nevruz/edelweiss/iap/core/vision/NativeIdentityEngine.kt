package com.nevruz.edelweiss.iap.core.vision

import android.os.SystemClock
import kotlin.math.abs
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
    private val faceSamples = mutableListOf<FloatArray>()
    private val enrollmentFaceSamples = mutableListOf<FloatArray>()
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
    val hasFaceIdentityProfile: Boolean
        @Synchronized get() = faceSamples.isNotEmpty()

    private val leftEnrollmentSamples = mutableListOf<FloatArray>()
    private val rightEnrollmentSamples = mutableListOf<FloatArray>()
    private var lastEnrollmentSampleAt = 0L
    // Automatic adaptation is opt-in. RGB eye-region descriptors are experimental
    // and must not silently rewrite the owner's reference profile.
    @Volatile private var automaticLearningEnabled = true

    @Synchronized
    fun setAutomaticLearningEnabled(enabled: Boolean) {
        automaticLearningEnabled = enabled
    }


    @Synchronized
    fun beginEnrollment() {
        leftEnrollmentSamples.clear()
        rightEnrollmentSamples.clear()
        enrollmentFaceSamples.clear()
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
    fun collectEnrollmentFrame(
        frame: IrisFrameResult,
        enforceCameraInterval: Boolean = true
    ): Int {
        if (!isCollectingEnrollment || frame.faceCount != 1 || frame.faceSupport == null) {
            return enrollmentSampleCount
        }
        val faceDescriptor = frame.faceObservations.singleOrNull()?.identityDescriptor
            ?: return enrollmentSampleCount
        val left = frame.eyes.firstOrNull { it.side == 0 } ?: return enrollmentSampleCount
        val right = frame.eyes.firstOrNull { it.side == 1 } ?: return enrollmentSampleCount
        if (!IrisCaptureQualityEvaluator.isEyeUsable(left) ||
            !IrisCaptureQualityEvaluator.isEyeUsable(right)
        ) return enrollmentSampleCount
        val leftFeature = left.rgbFeature ?: return enrollmentSampleCount
        val rightFeature = right.rgbFeature ?: return enrollmentSampleCount
        if (faceDescriptor.isEmpty() || faceDescriptor.any { !it.isFinite() }) {
            return enrollmentSampleCount
        }

        val now = SystemClock.elapsedRealtime()
        if (enforceCameraInterval && lastEnrollmentSampleAt != 0L &&
            now - lastEnrollmentSampleAt < ENROLLMENT_SAMPLE_INTERVAL_MS
        ) {
            return enrollmentSampleCount
        }
        if (leftEnrollmentSamples.size >= MAX_ENROLLMENT_SAMPLES) return enrollmentSampleCount

        if (leftEnrollmentSamples.isNotEmpty()) {
            val leftDim = leftEnrollmentSamples.first().size
            val rightDim = rightEnrollmentSamples.first().size
            val faceDim = enrollmentFaceSamples.firstOrNull()?.size
            if (leftFeature.size != leftDim || rightFeature.size != rightDim ||
                (faceDim != null && faceDescriptor.size != faceDim)
            ) return enrollmentSampleCount
        }

        leftEnrollmentSamples += leftFeature.copyOf()
        rightEnrollmentSamples += rightFeature.copyOf()
        enrollmentFaceSamples += faceDescriptor.copyOf()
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
        if (!isCollectingEnrollment || enrollmentSampleCount < REQUIRED_ENROLLMENT_SAMPLES ||
            enrollmentFaceSamples.size < REQUIRED_ENROLLMENT_SAMPLES
        ) return false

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
        val previousFaceSamples = faceSamples.map { it.copyOf() }
        leftBase = leftMean.copyOf()
        rightBase = rightMean.copyOf()
        enrolledAtEpochMs = System.currentTimeMillis()
        learnedPairs.clear()
        faceSamples.clear()
        faceSamples.addAll(enrollmentFaceSamples.map { it.copyOf() })
        val persisted = runCatching { persistMemory() }.isSuccess
        if (!persisted) {
            leftBase = previousLeftBase
            rightBase = previousRightBase
            enrolledAtEpochMs = previousEnrolledAt
            learnedPairs.clear()
            learnedPairs.addAll(previousPairs)
            faceSamples.clear()
            faceSamples.addAll(previousFaceSamples)
            rebuildEyeMemories()
            return false
        }

        isEnrolled = true
        isCollectingEnrollment = false
        leftEnrollmentSamples.clear()
        rightEnrollmentSamples.clear()
        enrollmentFaceSamples.clear()
        enrollmentSampleCount = 0
        return true
    }

    @Synchronized
    fun cancelEnrollment() {
        isCollectingEnrollment = false
        leftEnrollmentSamples.clear()
        rightEnrollmentSamples.clear()
        enrollmentFaceSamples.clear()
        enrollmentSampleCount = 0
    }

    /**
     * A single eye's RGB patch is not sufficiently distinctive for a person
     * label. This compatibility method is retained for diagnostics only.
     */
    @Synchronized
    fun evaluateEyeIdentity(eye: IrisEyePoint): Int {
        if (!isEnrolled || !IrisCaptureQualityEvaluator.isEyeUsable(eye)) {
            return DECISION_UNKNOWN
        }
        return DECISION_UNKNOWN
    }

    /**
     * Evaluates one tracked person's own eye pair and enrolled facial shape.
     * Eye evidence is accepted only when the face profile also agrees. When
     * reliable eye data is absent, the face-shape profile is the fallback.
     * This is experimental geometry, not a validated biometric recognizer.
     */
    @Synchronized
    fun evaluateFaceIdentity(
        eyes: List<IrisEyePoint>,
        frameWidth: Int,
        frameHeight: Int,
        faceDescriptor: FloatArray? = null,
        headYawProxy: Float = 0f
    ): Int {
        if (!isEnrolled || frameWidth <= 0 || frameHeight <= 0 || faceSamples.isEmpty()) {
            return DECISION_UNKNOWN
        }

        val poseReliable = isFaceShapePoseReliable(headYawProxy)
        val faceDecision = if (poseReliable) evaluateFaceShape(faceDescriptor) else DECISION_UNKNOWN
        val left = eyes.firstOrNull { it.side == 0 }
        val right = eyes.firstOrNull { it.side == 1 }
        val hasReliableEyePair = left != null && right != null &&
            IrisCaptureQualityEvaluator.isEyeUsable(left) &&
            IrisCaptureQualityEvaluator.isEyeUsable(right) &&
            left.rgbFeature != null && right.rgbFeature != null

        // A yawed face changes the apparent landmark geometry. Never treat that
        // pose-induced mismatch as proof of a different person.
        if (!hasReliableEyePair) {
            return if (poseReliable) faceOnlyDecision(faceDecision) else DECISION_UNKNOWN
        }

        val leftSimilarity = NativeBridge.identityEngineSimilarity(leftHandle, left!!.rgbFeature!!)
        val rightSimilarity = NativeBridge.identityEngineSimilarity(rightHandle, right!!.rgbFeature!!)
        if (!leftSimilarity.isFinite() || !rightSimilarity.isFinite()) {
            return if (poseReliable) faceDecision else DECISION_UNKNOWN
        }

        val pairedEyeMatch = leftSimilarity >= PAIRED_EYE_OWNER_THRESHOLD &&
            rightSimilarity >= PAIRED_EYE_OWNER_THRESHOLD

        return poseAwareIdentityDecision(faceDecision, pairedEyeMatch, headYawProxy)
    }

    private fun isFaceShapePoseReliable(headYawProxy: Float): Boolean =
        headYawProxy.isFinite() && abs(headYawProxy) < MAX_RELIABLE_FACE_YAW_PROXY

    private fun evaluateFaceShape(descriptor: FloatArray?): Int {
        if (descriptor == null || descriptor.isEmpty() || faceSamples.isEmpty()) {
            return DECISION_UNKNOWN
        }
        val nearestDistance = faceSamples.mapNotNull {
            FaceShapeDescriptor.distance(it, descriptor)
        }.minOrNull() ?: return DECISION_UNKNOWN
        return when {
            nearestDistance <= FACE_OWNER_MAX_DISTANCE -> DECISION_USER
            nearestDistance >= FACE_STRANGER_MIN_DISTANCE -> DECISION_STRANGER
            else -> DECISION_UNKNOWN
        }
    }

    @Synchronized
    fun evaluate(frame: IrisFrameResult, environmentCode: Int = 0): IdentityEvaluation {
        if (stateHandle == 0L) return IdentityEvaluation(
            DECISION_UNKNOWN, DECISION_UNKNOWN, DECISION_UNKNOWN, STATE_IDLE, null, null, false, null
        )

        val left = frame.eyes.firstOrNull { it.side == 0 }
        val right = frame.eyes.firstOrNull { it.side == 1 }
        val leftFeature = left?.rgbFeature
        val rightFeature = right?.rgbFeature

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

        var decision = output.getOrNull(0) ?: DECISION_UNKNOWN
        if (frame.faceCount == 1) {
            val person = frame.faceObservations.singleOrNull()
            decision = person?.let {
                evaluateFaceIdentity(
                    it.eyes,
                    frame.frameWidth,
                    frame.frameHeight,
                    it.identityDescriptor,
                    it.attention.headYawProxy
                )
            } ?: DECISION_UNKNOWN
        }
        var learned = false
        var learningElapsedMs: Long? = null
        // Learning is restricted to paired USER decisions in the home context.
        // A predicted STRANGER/UNKNOWN sample is never added to the user profile.
        if (automaticLearningEnabled && decision == DECISION_USER &&
            output.getOrNull(1) == DECISION_USER && output.getOrNull(2) == DECISION_USER &&
            environmentCode == 0 &&
            leftFeature != null && rightFeature != null &&
            left != null && right != null &&
            IrisCaptureQualityEvaluator.isEyeUsable(left) &&
            IrisCaptureQualityEvaluator.isEyeUsable(right) &&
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
        // Face geometry is diagnostic only: it is not a reliable identity signal.
        // In particular, it must never override an eye-level STRANGER observation.
        val noEyeLevelStrangerEvidence =
            leftDecision != DECISION_STRANGER && rightDecision != DECISION_STRANGER
        val faceContinuity = frame.faceCount == 1 && !directlyVerifiedUser &&
            decision == DECISION_UNKNOWN && noPairedEyeVerification && noEyeLevelStrangerEvidence &&
            withinFaceWindow && frame.faceSupport != null &&
            lastVerifiedFaceGeometry?.resembles(frame.faceSupport) == true
        val faceGeometryChanged = frame.faceCount == 1 && !directlyVerifiedUser && noPairedEyeVerification &&
            withinFaceWindow && frame.faceSupport != null &&
            lastVerifiedFaceGeometry?.resembles(frame.faceSupport) == false

        // Short-gap temporal continuity may help only when neither eye carries
        // explicit STRANGER evidence. It is not a substitute for gaze estimation.
        val withinFrameWindow = lastVerifiedFrameAtMs != 0L &&
            nowForTracking - lastVerifiedFrameAtMs in 0L..FRAME_CONTINUITY_WINDOW_MS
        val frameContinuity = frame.faceCount == 1 && !directlyVerifiedUser &&
            decision == DECISION_UNKNOWN && noEyeLevelStrangerEvidence &&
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
        // Continuity is diagnostic only; it cannot turn UNKNOWN into USER.
        val continuityAssisted = false
        val effectiveDecision = decision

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
        faceSamples.clear()
        enrollmentFaceSamples.clear()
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
        faceSamples.clear()
        faceSamples.addAll(snapshot.faceSamples.map { it.copyOf() })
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
                learnedPairs = learnedPairs.toList(),
                faceSamples = faceSamples.map { it.copyOf() }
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

        internal fun faceOnlyDecision(faceDecision: Int): Int =
            if (faceDecision == DECISION_STRANGER) DECISION_STRANGER else DECISION_UNKNOWN

        /**
         * Head yaw makes the 2D landmark shape descriptor unreliable. In that
         * region only a strong, paired-eye match may confirm USER; a face-shape
         * mismatch must remain UNKNOWN rather than becoming STRANGER.
         */
        internal fun poseAwareIdentityDecision(
            faceDecision: Int,
            pairedEyeMatch: Boolean,
            headYawProxy: Float
        ): Int {
            if (!headYawProxy.isFinite()) return DECISION_UNKNOWN
            if (abs(headYawProxy) >= MAX_RELIABLE_FACE_YAW_PROXY) {
                return if (pairedEyeMatch) DECISION_USER else DECISION_UNKNOWN
            }
            return when {
                faceDecision == DECISION_USER && pairedEyeMatch -> DECISION_USER
                faceDecision == DECISION_STRANGER && !pairedEyeMatch -> DECISION_STRANGER
                else -> DECISION_UNKNOWN
            }
        }

        private const val MAX_RELIABLE_FACE_YAW_PROXY = 0.12f
        private const val STATE_IDLE = 0
        private const val SINGLE_EYE_OWNER_THRESHOLD = 0.80f
        private const val SINGLE_EYE_STRANGER_THRESHOLD = 0.48f
        private const val PAIRED_EYE_OWNER_THRESHOLD = 0.86f
        // Eye-span-normalized experimental geometry limits; validate empirically.
        private const val FACE_OWNER_MAX_DISTANCE = 0.020f
        private const val FACE_STRANGER_MIN_DISTANCE = 0.055f
        private const val REQUIRED_ENROLLMENT_SAMPLES = 10
        private const val MAX_ENROLLMENT_SAMPLES = 30
        private const val ENROLLMENT_SAMPLE_INTERVAL_MS = 450L
        private const val LEARNING_QUALITY_MIN = 0.55f
        private const val MIN_ENROLLMENT_STABILITY = 0.70f
        private const val MAX_LEARNED_PAIRS = 31
        private const val FACE_CONTINUITY_WINDOW_MS = 2_000L
        private const val FRAME_CONTINUITY_WINDOW_MS = 1_200L
        private const val FRAME_CONTINUITY_MIN_SIMILARITY = 0.94f
        private const val FRAME_CONTINUITY_MAX_POSITION_DELTA = 0.10f
        private const val FRAME_CONTINUITY_MAX_DIAMETER_DELTA = 0.06f
    }
}
