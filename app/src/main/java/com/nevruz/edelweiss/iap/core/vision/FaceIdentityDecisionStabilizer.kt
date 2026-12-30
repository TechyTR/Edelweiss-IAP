package com.nevruz.edelweiss.iap.core.vision

/**
 * Stabilizes identity per tracked face. Temporary UNKNOWN frames caused by
 * blinks, blur or head turns do not erase a confirmed identity. A different
 * label replaces it only after consecutive face-match evidence.
 */
class FaceIdentityDecisionStabilizer(
    private val requiredFrames: Int = 2,
    private val confirmationWindowMs: Long = 800L,
    private val trackTtlMs: Long = 2_500L
) {
    private data class TrackEvidence(
        var consecutiveCandidateFrames: Int,
        var lastSeenMs: Long,
        var candidateDecision: Int,
        var confirmedDecision: Int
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
            return evidence.confirmedDecision
        }

        if (evidence != null && candidate == evidence.confirmedDecision) {
            evidence.lastSeenMs = timestampMs
            evidence.candidateDecision = candidate
            evidence.consecutiveCandidateFrames = 0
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
