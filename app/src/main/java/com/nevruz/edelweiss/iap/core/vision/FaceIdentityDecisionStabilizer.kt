package com.nevruz.edelweiss.iap.core.vision

/**
 * Confirms low-similarity stranger candidates independently for each persistent
 * face track. Detector ordering changes cannot transfer one person's decision
 * to another. A weak or missing observation resets the candidate streak.
 */
class FaceIdentityDecisionStabilizer(
    private val requiredFrames: Int = 3,
    private val confirmationWindowMs: Long = 650L,
    private val trackTtlMs: Long = 1_200L
) {
    private data class TrackEvidence(
        var consecutiveStrangerFrames: Int,
        var lastSeenMs: Long
    )

    private val evidenceByTrack = mutableMapOf<Long, TrackEvidence>()

    @Synchronized
    fun update(trackId: Long, candidate: Int, timestampMs: Long): Int {
        evidenceByTrack.entries.removeAll { timestampMs - it.value.lastSeenMs > trackTtlMs }
        if (candidate == NativeIdentityEngine.DECISION_USER) {
            evidenceByTrack.remove(trackId)
            return NativeIdentityEngine.DECISION_USER
        }
        if (candidate != NativeIdentityEngine.DECISION_STRANGER) {
            evidenceByTrack.remove(trackId)
            return NativeIdentityEngine.DECISION_UNKNOWN
        }

        val evidence = evidenceByTrack[trackId]
        val next = if (evidence == null || timestampMs - evidence.lastSeenMs > confirmationWindowMs) {
            TrackEvidence(1, timestampMs)
        } else {
            TrackEvidence(evidence.consecutiveStrangerFrames + 1, timestampMs)
        }
        evidenceByTrack[trackId] = next
        return if (next.consecutiveStrangerFrames >= requiredFrames) {
            NativeIdentityEngine.DECISION_STRANGER
        } else {
            NativeIdentityEngine.DECISION_UNKNOWN
        }
    }

    @Synchronized
    fun reset() {
        evidenceByTrack.clear()
    }
}
