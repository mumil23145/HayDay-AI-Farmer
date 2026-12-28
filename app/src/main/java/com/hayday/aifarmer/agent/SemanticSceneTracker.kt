package com.hayday.aifarmer.agent

/**
 * Associates detections from consecutive screenshots with persistent semantic
 * entity IDs. This is geometric/temporal bookkeeping, not a vision detector:
 * callers must supply normalized regions and semantic roles from an upstream
 * observation pipeline.
 *
 * A match is one-to-one per frame. IDs are generated locally and never encode
 * screen coordinates, so downstream transition analysis can compare the same
 * plot across small layout shifts.
 */
class SemanticSceneTracker(
    private val minimumAssociationScore: Float = 0.30f,
    private val maximumCenterDistance: Float = 0.12f,
    private val maximumGapMillis: Long = 2_000L
) {
    private data class Track(
        val id: String,
        val entity: SemanticEntity,
        val lastSeenMillis: Long
    )

    private data class Candidate(
        val trackIndex: Int,
        val detectionIndex: Int,
        val score: Float
    )

    private val tracks = mutableListOf<Track>()
    private var nextId = 1L
    private var lastTimestampMillis: Long? = null

    init {
        require(minimumAssociationScore in 0f..1f)
        require(maximumCenterDistance > 0f)
        require(maximumGapMillis >= 0L)
    }

    @Synchronized
    fun update(observation: SceneObservation): SceneObservation {
        val previousTimestamp = lastTimestampMillis
        require(previousTimestamp == null || observation.timestampMillis >= previousTimestamp) {
            "Scene timestamps must be monotonic."
        }
        require(observation.entities.map { it.id }.distinct().size == observation.entities.size) {
            "An input scene cannot contain duplicate detection IDs."
        }

        tracks.removeAll { observation.timestampMillis - it.lastSeenMillis > maximumGapMillis }

        val candidates = mutableListOf<Candidate>()
        tracks.forEachIndexed { trackIndex, track ->
            observation.entities.forEachIndexed { detectionIndex, detection ->
                associationScore(track.entity, detection)?.let { score ->
                    if (score >= minimumAssociationScore) {
                        candidates += Candidate(trackIndex, detectionIndex, score)
                    }
                }
            }
        }

        val matchedTracks = mutableSetOf<Int>()
        val matchedDetections = mutableSetOf<Int>()
        val detectionToTrackId = mutableMapOf<Int, String>()

        candidates.sortedByDescending { it.score }.forEach { candidate ->
            if (candidate.trackIndex !in matchedTracks &&
                candidate.detectionIndex !in matchedDetections
            ) {
                matchedTracks += candidate.trackIndex
                matchedDetections += candidate.detectionIndex
                detectionToTrackId[candidate.detectionIndex] = tracks[candidate.trackIndex].id
            }
        }

        val updatedEntities = observation.entities.mapIndexed { index, detection ->
            val stableId = detectionToTrackId[index] ?: newId()
            detection.copy(id = stableId)
        }

        val updatedTracks = updatedEntities.map { entity ->
            Track(entity.id, entity, observation.timestampMillis)
        }
        tracks.removeAll { track -> updatedTracks.any { it.id == track.id } }
        tracks += updatedTracks
        lastTimestampMillis = observation.timestampMillis

        return observation.copy(entities = updatedEntities)
    }

    @Synchronized
    fun reset() {
        tracks.clear()
        nextId = 1L
        lastTimestampMillis = null
    }

    private fun newId(): String = "semantic-entity-%06d".format(nextId++)

    private fun associationScore(previous: SemanticEntity, current: SemanticEntity): Float? {
        if (!rolesCanBelongToSameEntity(previous.role, current.role)) return null
        val a = previous.observedRegion ?: return null
        val b = current.observedRegion ?: return null

        val intersectionLeft = maxOf(a.left, b.left)
        val intersectionTop = maxOf(a.top, b.top)
        val intersectionRight = minOf(a.right, b.right)
        val intersectionBottom = minOf(a.bottom, b.bottom)
        val intersection = maxOf(0f, intersectionRight - intersectionLeft) *
            maxOf(0f, intersectionBottom - intersectionTop)
        val areaA = (a.right - a.left) * (a.bottom - a.top)
        val areaB = (b.right - b.left) * (b.bottom - b.top)
        val union = areaA + areaB - intersection
        val iou = if (union > 0f) intersection / union else 0f

        val centerAx = (a.left + a.right) / 2f
        val centerAy = (a.top + a.bottom) / 2f
        val centerBx = (b.left + b.right) / 2f
        val centerBy = (b.top + b.bottom) / 2f
        val dx = centerAx - centerBx
        val dy = centerAy - centerBy
        val distance = kotlin.math.sqrt(dx * dx + dy * dy)

        if (iou == 0f && distance > maximumCenterDistance) return null
        val proximity = (1f - distance / maximumCenterDistance).coerceIn(0f, 1f)
        return maxOf(iou, proximity * 0.5f)
    }

    private fun rolesCanBelongToSameEntity(before: SemanticRole, after: SemanticRole): Boolean {
        if (before == after || before == SemanticRole.UNKNOWN || after == SemanticRole.UNKNOWN) {
            return true
        }
        return (before == SemanticRole.EMPTY_PLOT && after == SemanticRole.GROWING_WHEAT) ||
            (before == SemanticRole.GROWING_WHEAT && after == SemanticRole.HARVEST_READY_PLOT) ||
            (before == SemanticRole.EMPTY_PLOT && after == SemanticRole.HARVEST_READY_PLOT) ||
            // Harvesting returns the same plot to its empty state; preserve its identity.
            (before == SemanticRole.HARVEST_READY_PLOT && after == SemanticRole.EMPTY_PLOT)
    }
}
