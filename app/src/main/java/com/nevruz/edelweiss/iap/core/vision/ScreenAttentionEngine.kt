package com.nevruz.edelweiss.iap.core.vision

import com.nevruz.edelweiss.iap.core.sensor.SensorFusionSnapshot
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

enum class AttentionState { UNKNOWN, NOT_LOOKING, LOOKING, EXEMPT }

data class TrackedAttention(
    val faceIndex: Int,
    val trackId: Long,
    val state: AttentionState,
    val score: Float,
    val confidence: Float,
    val isOwner: Boolean,
    val gazeMode: GazeMode = GazeMode.UNCERTAIN
)

data class ScreenAttentionSnapshot(
    val people: List<TrackedAttention>,
    val ownerTrackId: Long?,
    val otherPeopleLooking: Int,
    val unassignedLooking: Int
)

/**
 * Tracks face attention and combines signed eye-in-head deviation with head
 * direction. Sensor context only adjusts evidence quality and temporal
 * stability; it never decides whether someone is looking at the display.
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
        var confidence: Float = 0f,
        var gazeMode: GazeMode = GazeMode.UNCERTAIN
    )

    private val tracks = mutableListOf<Track>()
    private var nextId = 1L
    private var ownerTrackId: Long? = null
    private var previousDeviceOrientation: FloatArray? = null
    private var previousOrientationTimestampNanos: Long = 0L

    @Synchronized
    fun reset() {
        tracks.clear()
        ownerTrackId = null
        previousDeviceOrientation = null
        previousOrientationTimestampNanos = 0L
        nextId = 1L
    }

    @Synchronized
    fun process(
        faces: List<FaceAttentionObservation>,
        timestampMs: Long,
        directlyVerifiedOwnerIndex: Int? = null,
        knownNonOwnerIndices: Set<Int> = emptySet(),
        sensorSnapshot: SensorFusionSnapshot? = null,
        calibrationProfile: GazeCalibrationEngine.Profile? = null
    ): ScreenAttentionSnapshot {
        tracks.removeAll { timestampMs - it.lastSeenMs > TRACK_TTL_MS }
        if (ownerTrackId != null && tracks.none { it.id == ownerTrackId }) ownerTrackId = null

        val sensorMoving = sensorSnapshot?.isMoving == true ||
            (sensorSnapshot?.let(::hasSignificantDeviceRotation) == true)
        val sensorQuality = sensorSnapshot?.qualityMultiplier() ?: 0.86f
        val unmatched = tracks.toMutableSet()
        val assigned = mutableListOf<Pair<Int, Track>>()

        faces.take(MAX_TRACKED_FACES).forEachIndexed { index, face ->
            val match = unmatched
                .map { track -> track to associationCost(track, face) }
                .filter { it.second <= MAX_ASSOCIATION_COST }
                .minByOrNull { it.second }
                ?.first
            val track = match ?: Track(
                id = nextId++, x = face.centerX, y = face.centerY,
                width = face.width, height = face.height, lastSeenMs = timestampMs
            ).also { tracks += it }
            unmatched.remove(track)
            // Keep identity tracking and geometry updates lightweight here. Gaze is
            // evaluated only after the current owner has been assigned below.
            track.x = face.centerX
            track.y = face.centerY
            track.width = face.width
            track.height = face.height
            track.lastSeenMs = timestampMs
            assigned += index to track
        }

        directlyVerifiedOwnerIndex?.let { index ->
            assigned.firstOrNull { it.first == index }?.second?.let { ownerTrackId = it.id }
        }
        // A known non-owner at the previous owner's track means the person changed.
        // Release that track immediately so their gaze is evaluated in this frame.
        if (ownerTrackId != null && assigned.any { (faceIndex, track) ->
                faceIndex in knownNonOwnerIndices && track.id == ownerTrackId
            }
        ) {
            ownerTrackId = null
        }

        assigned.forEach { (faceIndex, track) ->
            val face = faces[faceIndex]
            if (track.id == ownerTrackId) {
                markOwnerExempt(track)
            } else {
                updateTrack(track, face, timestampMs, sensorQuality, sensorMoving, calibrationProfile)
            }
        }

        val people = assigned.map { (faceIndex, track) ->
            TrackedAttention(
                faceIndex = faceIndex,
                trackId = track.id, state = track.state,
                score = track.score, confidence = track.confidence,
                isOwner = track.id == ownerTrackId, gazeMode = track.gazeMode
            )
        }
        val otherLooking = people.count { !it.isOwner && it.state == AttentionState.LOOKING }
        val unassigned = if (ownerTrackId == null) people.count { it.state == AttentionState.LOOKING } else 0
        return ScreenAttentionSnapshot(people, ownerTrackId, otherLooking, unassigned)
    }

    private fun hasSignificantDeviceRotation(snapshot: SensorFusionSnapshot): Boolean {
        val current = snapshot.orientationRadians
        if (snapshot.rotationSampleAgeMs !in 0L..250L || current == null || current.size < 3) return false
        val previous = previousDeviceOrientation
        val timestamp = snapshot.rotationTimestampNanos
        if (timestamp <= previousOrientationTimestampNanos) return false
        previousDeviceOrientation = current.copyOf()
        if (previous == null || previous.size < 3) {
            previousOrientationTimestampNanos = timestamp
            return false
        }
        previousOrientationTimestampNanos = timestamp
        val changed = (0..2).any { index ->
            val delta = current[index] - previous[index]
            val wrapped = ((delta + Math.PI.toFloat()) % (2f * Math.PI.toFloat())) - Math.PI.toFloat()
            abs(wrapped) >= DEVICE_ROTATION_DWELL_RESET_RAD
        }
        return changed
    }

    /**
     * A directly recognised owner is exempt from gaze classification.
     * Screen privacy only needs gaze evidence for people other than USER.
     */
    private fun markOwnerExempt(track: Track) {
        track.candidateSinceMs = 0L
        track.belowThresholdSinceMs = 0L
        track.candidateFrames = 0
        track.state = AttentionState.EXEMPT
        track.score = 0f
        track.confidence = 0f
        track.gazeMode = GazeMode.UNCERTAIN
    }

    private fun updateTrack(
        track: Track,
        face: FaceAttentionObservation,
        now: Long,
        sensorQuality: Float,
        sensorMoving: Boolean,
        calibrationProfile: GazeCalibrationEngine.Profile?
    ) {
        // A track that was exempt as USER but is now a known non-owner must
        // re-enter ordinary attention evaluation from UNKNOWN, never inherit EXEMPT.
        if (track.state == AttentionState.EXEMPT) {
            track.state = AttentionState.UNKNOWN
            track.candidateSinceMs = 0L
            track.belowThresholdSinceMs = 0L
            track.candidateFrames = 0
        }
        val fused = HeadGazeFusionEngine.evaluate(face, calibrationProfile)
        val pitchScore = if (face.headPitchProxy in MIN_HEAD_PITCH..MAX_HEAD_PITCH) 1f else 0.35f
        val score = if (fused.mode == GazeMode.SIDE) {
            (0.70f + (fused.screenAlignment - 0.56f) * 0.50f).coerceIn(0f, 1f)
        } else {
            (fused.screenAlignment * 0.88f + pitchScore * 0.12f).coerceIn(0f, 1f)
        }
        val confidence = (fused.confidence * sensorQuality).coerceIn(0f, 1f)

        track.x = face.centerX
        track.y = face.centerY
        track.width = face.width
        track.height = face.height
        track.lastSeenMs = now
        track.score = score
        track.confidence = confidence
        track.gazeMode = fused.mode

        // Strong phone motion invalidates an in-progress dwell window. It does
        // not erase a confirmed state immediately; ordinary release hysteresis applies.
        if (sensorMoving) {
            track.candidateFrames = 0
            track.candidateSinceMs = 0L
            if (track.state != AttentionState.LOOKING) track.state = AttentionState.UNKNOWN
            return
        }

        if (confidence < MIN_CONFIDENCE || fused.visibleEyeCount == 0 ||
            fused.mode == GazeMode.AWAY || fused.mode == GazeMode.UNCERTAIN
        ) {
            track.candidateFrames = 0
            track.candidateSinceMs = 0L
            if (track.state == AttentionState.LOOKING) {
                if (track.belowThresholdSinceMs == 0L) track.belowThresholdSinceMs = now
                else if (now - track.belowThresholdSinceMs >= LOW_CONFIDENCE_RELEASE_MS) {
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
            val requiredDwell = if (fused.mode == GazeMode.SIDE) SIDE_GAZE_DWELL_MS else DIRECT_GAZE_DWELL_MS
            if (track.candidateFrames >= REQUIRED_FRAMES && now - track.candidateSinceMs >= requiredDwell) {
                track.state = AttentionState.LOOKING
            }
        } else {
            track.candidateFrames = 0
            track.candidateSinceMs = 0L
            if (score <= LOOKING_EXIT_SCORE) {
                if (track.belowThresholdSinceMs == 0L) track.belowThresholdSinceMs = now
                if (now - track.belowThresholdSinceMs >= RELEASE_DWELL_MS) track.state = AttentionState.NOT_LOOKING
            } else {
                track.belowThresholdSinceMs = 0L
                if (track.state != AttentionState.LOOKING) track.state = AttentionState.UNKNOWN
            }
        }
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
        private const val MAX_TRACKED_FACES = 5
        private const val MAX_ASSOCIATION_COST = 0.18f
        // Phone users naturally look slightly down from a front camera mounted
        // near the top edge. Keep pitch as a soft cue rather than a narrow gate.
        private const val MIN_HEAD_PITCH = 0.04f
        private const val MAX_HEAD_PITCH = 0.78f
        private const val MIN_CONFIDENCE = 0.32f
        private const val LOOKING_ENTER_SCORE = 0.57f
        private const val LOOKING_EXIT_SCORE = 0.40f
        private const val REQUIRED_FRAMES = 3
        private const val DIRECT_GAZE_DWELL_MS = 350L
        private const val SIDE_GAZE_DWELL_MS = 550L
        private const val RELEASE_DWELL_MS = 550L
        private const val LOW_CONFIDENCE_RELEASE_MS = 400L
        private const val DEVICE_ROTATION_DWELL_RESET_RAD = 0.08f
    }
}
