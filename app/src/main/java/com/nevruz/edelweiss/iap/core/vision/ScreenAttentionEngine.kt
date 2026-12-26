package com.nevruz.edelweiss.iap.core.vision

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

enum class AttentionState { UNKNOWN, NOT_LOOKING, LOOKING }

data class TrackedAttention(
    val trackId: Long,
    val state: AttentionState,
    val score: Float,
    val confidence: Float,
    val isOwner: Boolean
)

data class ScreenAttentionSnapshot(
    val people: List<TrackedAttention>,
    val ownerTrackId: Long?,
    val otherPeopleLooking: Int,
    val unassignedLooking: Int
)

/**
 * Camera-relative screen-attention estimator.
 *
 * It combines head orientation and both available eye-direction cues, tracks
 * faces across frames, and applies dwell/hysteresis. It deliberately does not
 * call a face "the owner" unless the existing identity engine directly verifies
 * that single face. The geometric cues are provisional until screen calibration.
 */
class ScreenAttentionEngine {
    private data class Track(
        val id: Long,
        var x: Float,
        var y: Float,
        var width: Float,
        var height: Float,
        var lastSeenMs: Long,
        var candidateSinceMs: Long = 0L,
        var belowThresholdSinceMs: Long = 0L,
        var candidateFrames: Int = 0,
        var state: AttentionState = AttentionState.UNKNOWN,
        var score: Float = 0f,
        var confidence: Float = 0f
    )

    private val tracks = mutableListOf<Track>()
    private var nextId = 1L
    private var ownerTrackId: Long? = null

    @Synchronized
    fun reset() {
        tracks.clear()
        ownerTrackId = null
        nextId = 1L
    }

    @Synchronized
    fun process(
        faces: List<FaceAttentionObservation>,
        timestampMs: Long,
        directlyVerifiedOwnerIndex: Int? = null
    ): ScreenAttentionSnapshot {
        tracks.removeAll { timestampMs - it.lastSeenMs > TRACK_TTL_MS }
        // Do not retain an owner identity after its underlying track has expired.
        if (ownerTrackId != null && tracks.none { it.id == ownerTrackId }) {
            ownerTrackId = null
        }
        val unmatched = tracks.toMutableSet()
        val assigned = mutableListOf<Pair<Int, Track>>()

        // Greedy nearest-center association with scale consistency. With the
        // configured maximum of three faces this is cheap and deterministic.
        faces.forEachIndexed { index, face ->
            val match = unmatched
                .map { track -> track to associationCost(track, face) }
                .filter { it.second <= MAX_ASSOCIATION_COST }
                .minByOrNull { it.second }
                ?.first
            val track = match ?: Track(
                id = nextId++,
                x = face.centerX,
                y = face.centerY,
                width = face.width,
                height = face.height,
                lastSeenMs = timestampMs
            ).also { tracks += it }
            unmatched.remove(track)
            updateTrack(track, face, timestampMs)
            assigned += index to track
        }

        directlyVerifiedOwnerIndex?.let { index ->
            assigned.firstOrNull { it.first == index }?.second?.let { ownerTrackId = it.id }
        }

        val people = assigned.map { (_, track) ->
            TrackedAttention(
                trackId = track.id,
                state = track.state,
                score = track.score,
                confidence = track.confidence,
                isOwner = track.id == ownerTrackId
            )
        }
        val otherLooking = people.count { !it.isOwner && it.state == AttentionState.LOOKING }
        val unassigned = if (ownerTrackId == null) {
            people.count { it.state == AttentionState.LOOKING }
        } else 0
        return ScreenAttentionSnapshot(people, ownerTrackId, otherLooking, unassigned)
    }

    private fun updateTrack(track: Track, face: FaceAttentionObservation, now: Long) {
        val (score, confidence) = estimate(face)
        track.x = face.centerX
        track.y = face.centerY
        track.width = face.width
        track.height = face.height
        track.lastSeenMs = now
        track.score = score
        track.confidence = confidence

        if (confidence < MIN_CONFIDENCE) {
            track.candidateFrames = 0
            track.candidateSinceMs = 0L

            // Expire LOOKING when usable evidence disappears while the face remains tracked.
            if (track.state == AttentionState.LOOKING) {
                if (track.belowThresholdSinceMs == 0L) {
                    track.belowThresholdSinceMs = now
                } else if (now - track.belowThresholdSinceMs >= LOW_CONFIDENCE_RELEASE_MS) {
                    track.state = AttentionState.UNKNOWN
                }
            } else {
                track.state = AttentionState.UNKNOWN
                track.belowThresholdSinceMs = 0L
            }
            return
        }

        if (score >= LOOKING_ENTER_SCORE) {
            if (track.candidateSinceMs == 0L) track.candidateSinceMs = now
            track.candidateFrames++
            track.belowThresholdSinceMs = 0L
            if (track.candidateFrames >= REQUIRED_FRAMES &&
                now - track.candidateSinceMs >= MIN_DWELL_MS
            ) track.state = AttentionState.LOOKING
        } else {
            track.candidateFrames = 0
            track.candidateSinceMs = 0L
            if (score <= LOOKING_EXIT_SCORE) {
                if (track.belowThresholdSinceMs == 0L) track.belowThresholdSinceMs = now
                if (now - track.belowThresholdSinceMs >= RELEASE_DWELL_MS) {
                    track.state = AttentionState.NOT_LOOKING
                }
            } else {
                track.belowThresholdSinceMs = 0L
                if (track.state != AttentionState.LOOKING) track.state = AttentionState.UNKNOWN
            }
        }
    }

    private fun estimate(face: FaceAttentionObservation): Pair<Float, Float> {
        val yaw = (1f - abs(face.headYawProxy) / MAX_HEAD_YAW_PROXY).coerceIn(0f, 1f)
        // A broad plausible range only rejects extreme landmark/pose failures.
        val pitch = if (face.headPitchProxy in MIN_HEAD_PITCH..MAX_HEAD_PITCH) 1f else 0.35f
        val headScore = yaw * 0.78f + pitch * 0.22f

        val eyeOffsets = listOfNotNull(
            face.leftEyeHorizontalOffset,
            face.rightEyeHorizontalOffset
        )
        val verticalOffsets = listOfNotNull(
            face.leftEyeVerticalOffset,
            face.rightEyeVerticalOffset
        )
        val eyeScore = if (eyeOffsets.isEmpty()) {
            0f
        } else {
            val horizontal = eyeOffsets.map { (1f - abs(it) / MAX_EYE_OFFSET).coerceIn(0f, 1f) }.average().toFloat()
            val vertical = if (verticalOffsets.isEmpty()) 0.5f else
                verticalOffsets.map { if (it in 0.05f..0.95f) 1f else 0.25f }.average().toFloat()
            horizontal * 0.82f + vertical * 0.18f
        }

        val eyeCount = eyeOffsets.size
        val confidence = when (eyeCount) {
            2 -> 0.82f
            1 -> 0.56f
            else -> 0.30f
        }
        val combined = if (eyeCount == 0) headScore * 0.72f else headScore * 0.55f + eyeScore * 0.45f
        // A single visible eye is weaker evidence, but should remain usable when
        // its landmark quality and temporal consistency are good. Head-only
        // observations remain below the promotion threshold.
        val adjustedConfidence = confidence * when (eyeCount) {
            2 -> 1f
            1 -> 0.90f
            else -> 0.72f
        }
        return combined.coerceIn(0f, 1f) to adjustedConfidence
    }

    private fun associationCost(track: Track, face: FaceAttentionObservation): Float {
        val centerDistance = sqrt(
            (track.x - face.centerX) * (track.x - face.centerX) +
                (track.y - face.centerY) * (track.y - face.centerY)
        )
        val scaleDelta = abs(track.width - face.width) / max(track.width, face.width).coerceAtLeast(0.01f)
        return centerDistance + scaleDelta * 0.12f
    }

    companion object {
        private const val TRACK_TTL_MS = 1_000L
        private const val MAX_ASSOCIATION_COST = 0.18f
        private const val MAX_HEAD_YAW_PROXY = 0.20f
        private const val MAX_EYE_OFFSET = 0.42f
        private const val MIN_HEAD_PITCH = 0.12f
        private const val MAX_HEAD_PITCH = 0.62f
        private const val MIN_CONFIDENCE = 0.45f
        private const val LOOKING_ENTER_SCORE = 0.70f
        private const val LOOKING_EXIT_SCORE = 0.43f
        private const val REQUIRED_FRAMES = 3
        private const val MIN_DWELL_MS = 350L
        private const val RELEASE_DWELL_MS = 550L
        private const val LOW_CONFIDENCE_RELEASE_MS = 400L
    }
}
