package com.nevruz.edelweiss.iap.core.vision

/**
 * Stabilizes identity per tracked face. Brief UNKNOWN frames caused by blinks,
 * blur or a quick pose change do not erase a confirmed identity. Prolonged
 * ambiguous evidence expires the old label so a different person at the same
 * camera position is not accidentally inherited as USER.
 */
class FaceIdentityDecisionStabilizer(
    private val requiredFrames: Int = 2,
    private val confirmationWindowMs: Long = 800L,
    private val unknownGraceMs: Long = 800L,
    private val trackTtlMs: Long = 2_500L
) {
    private data class TrackEvidence(
        var consecutiveCandidateFrames: Int,
        var lastSeenMs: Long,
        var candidateDecision: Int,
        var confirmedDecision: Int,
        var unknownSinceMs: Long = 0L
    )

    private val evidenceByTrack = mutableMapOf<Long, TrackEvidence>()

    @Synchronized
    fun update(trackId: Long, candidate: Int, timestampMs: Long): Int {
        evidenceByTrack.entries.removeAll { timestampMs - it.value.lastSeenMs > trackTtlMs }
        val evidence = evidenceByTrack[trackId]

        if (candidate == NativeIdentityEngine.DECISION_UNKNOWN) {
            if (evidence == null) return NativeIdentityEngine.DECISION_UNKNOWN
            evidence.lastSeenMs = timestampMs
            evidence.candidateDecision = NativeIdentityEngine.DECISION_UNKNOWN
            evidence.consecutiveCandidateFrames = 0
            if (evidence.unknownSinceMs == 0L) evidence.unknownSinceMs = timestampMs
            // Stranger labels are intentionally fragile: uncertain evidence
            // immediately revokes them. Enrolled owner identity keeps its grace period.
            if (evidence.confirmedDecision == NativeIdentityEngine.DECISION_STRANGER ||
                timestampMs - evidence.unknownSinceMs > unknownGraceMs
            ) {
                evidence.confirmedDecision = NativeIdentityEngine.DECISION_UNKNOWN
            }
            return evidence.confirmedDecision
        }

        if (evidence != null && candidate == evidence.confirmedDecision) {
            evidence.lastSeenMs = timestampMs
            evidence.candidateDecision = candidate
            evidence.consecutiveCandidateFrames = 0
            evidence.unknownSinceMs = 0L
            return candidate
        }

        val sameCandidate = evidence != null &&
            evidence.candidateDecision == candidate &&
            timestampMs - evidence.lastSeenMs <= confirmationWindowMs
        val count = if (sameCandidate) evidence!!.consecutiveCandidateFrames + 1 else 1
        val next = evidence ?: TrackEvidence(
            consecutiveCandidateFrames = 0,
            lastSeenMs = timestampMs,
            candidateDecision = candidate,
            confirmedDecision = NativeIdentityEngine.DECISION_UNKNOWN
        )
        next.candidateDecision = candidate
        next.consecutiveCandidateFrames = count
        next.lastSeenMs = timestampMs
        next.unknownSinceMs = 0L

        if (count >= requiredFrames) {
            next.confirmedDecision = candidate
            next.consecutiveCandidateFrames = 0
            evidenceByTrack[trackId] = next
            return candidate
        }

        evidenceByTrack[trackId] = next
        return next.confirmedDecision
    }

    @Synchronized
    fun reset() = evidenceByTrack.clear()
}

/**
 * Resolves the privacy-facing label independently from biometric similarity.
 * A verified owner is always USER. A non-owner/ambiguous face becomes STRANGER
 * only after sustained screen-facing gaze; otherwise it remains UNKNOWN.
 */
object ScreenPrivacyDecisionPolicy {
    fun resolve(
        rawIdentityDecision: Int,
        attentionState: AttentionState?
    ): Int = when {
        rawIdentityDecision == NativeIdentityEngine.DECISION_USER ->
            NativeIdentityEngine.DECISION_USER
        attentionState == AttentionState.LOOKING ->
            NativeIdentityEngine.DECISION_STRANGER
        else -> NativeIdentityEngine.DECISION_UNKNOWN
    }
}
