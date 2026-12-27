package com.nevruz.edelweiss.iap.core.vision

/**
 * Keeps identity decisions per stable eye-track key. Confirmed decisions survive
 * brief UNKNOWN frames caused by exposure/blur, while contradictory evidence must
 * pass a fresh multi-frame confirmation before replacing the prior state.
 */
class FaceIdentityDecisionStabilizer(
    private val requiredFrames: Int = 3,
    private val confirmationWindowMs: Long = 900L,
    private val confirmedGraceMs: Long = 1_500L,
    private val trackTtlMs: Long = 2_500L
) {
    private data class TrackEvidence(
        var consecutiveCandidateFrames: Int,
        var lastSeenMs: Long,
        var candidateDecision: Int,
        var confirmedDecision: Int,
        var confirmedAtMs: Long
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
            return if (evidence.confirmedDecision != NativeIdentityEngine.DECISION_UNKNOWN &&
                timestampMs - evidence.confirmedAtMs <= confirmedGraceMs
            ) evidence.confirmedDecision else NativeIdentityEngine.DECISION_UNKNOWN
        }

        if (evidence != null && candidate == evidence.confirmedDecision) {
            evidence.lastSeenMs = timestampMs
            evidence.candidateDecision = candidate
            evidence.consecutiveCandidateFrames = 0
            evidence.confirmedAtMs = timestampMs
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
            confirmedDecision = NativeIdentityEngine.DECISION_UNKNOWN,
            confirmedAtMs = 0L
        )
        next.candidateDecision = candidate
        next.consecutiveCandidateFrames = count
        next.lastSeenMs = timestampMs
        if (count >= requiredFrames) {
            next.confirmedDecision = candidate
            next.confirmedAtMs = timestampMs
            next.consecutiveCandidateFrames = 0
            evidenceByTrack[trackId] = next
            return candidate
        }
        evidenceByTrack[trackId] = next
        return NativeIdentityEngine.DECISION_UNKNOWN
    }

    @Synchronized
    fun reset() = evidenceByTrack.clear()
}
