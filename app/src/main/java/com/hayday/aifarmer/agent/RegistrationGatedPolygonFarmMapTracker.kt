package com.hayday.aifarmer.agent

/**
 * Polygon-first farm-map tracker. Polygon identity association is performed
 * after camera registration; matched detections update the corresponding map
 * record, unmatched detections receive new IDs, and briefly missing plots are
 * retained. This consumes detections and registration supplied upstream.
 */
class RegistrationGatedPolygonFarmMapTracker(
    private val association: PolygonAssociation = PolygonAssociation(),
    private val minimumRegistrationConfidence: Float = 0.70f,
    private val retentionMillis: Long = 120_000L
) {
    sealed class Result {
        data class Accepted(
            val snapshot: FarmMapSnapshot,
            /** Polygon geometry in the same shared-scene coordinates as snapshot plot centers. */
            val polygonsById: Map<String, List<Pair<Float, Float>>>
        ) : Result()
        data class Rejected(val reason: String) : Result()
    }

    init {
        require(minimumRegistrationConfidence.isFinite() &&
            minimumRegistrationConfidence in 0f..1f)
        require(retentionMillis >= 0L)
    }

    fun update(
        previous: FarmMapSnapshot,
        previousPolygonsById: Map<String, List<Pair<Float, Float>>>,
        currentFramePlots: List<FarmMapPlot>,
        currentFramePolygons: List<PlotPolygon>,
        registration: ScaleTranslationRegistration,
        shopLandmarkSeen: Boolean,
        capturedAtMillis: Long
    ): Result {
        if (!previous.isStructurallyValid()) {
            return Result.Rejected("Previous farm map is structurally invalid.")
        }
        if (capturedAtMillis < previous.updatedAtMillis) {
            return Result.Rejected("Capture timestamp precedes the previous map.")
        }
        if (!registration.stable ||
            !registration.scale.isFinite() || registration.scale !in 0.5f..2f ||
            !registration.dx.isFinite() || !registration.dy.isFinite() ||
            !registration.confidence.isFinite() ||
            registration.confidence < minimumRegistrationConfidence ||
            registration.confidence !in 0f..1f ||
            registration.inlierCount <= 0 ||
            registration.totalMatches < registration.inlierCount
        ) {
            return Result.Rejected("Camera registration is not sufficiently reliable.")
        }
        val previousIds = previous.plots.map { it.id }.toSet()
        if (previousPolygonsById.keys != previousIds) {
            return Result.Rejected("Previous polygon geometry must cover every map plot exactly.")
        }
        if (currentFramePlots.size != currentFramePolygons.size ||
            currentFramePlots.any {
                !it.centerX.isFinite() || it.centerX !in 0f..1f ||
                    !it.centerY.isFinite() || it.centerY !in 0f..1f ||
                    !it.confidence.isFinite() || it.confidence !in 0f..1f ||
                    it.lastSeenMillis !in 0L..capturedAtMillis
            }
        ) {
            return Result.Rejected("Current plot detections and polygons are inconsistent or invalid.")
        }
        if (currentFramePolygons.map { it.id }.distinct().size != currentFramePolygons.size ||
            currentFramePolygons.any { it.id.isBlank() }
        ) {
            return Result.Rejected("Current polygon IDs must be unique and non-blank.")
        }

        val previousPolygons = previous.plots.map { plot ->
            PlotPolygon(plot.id, previousPolygonsById.getValue(plot.id))
        }
        val matched = association.associate(previousPolygons, currentFramePolygons, registration)
            ?: return Result.Rejected("Polygon association rejected invalid or ambiguous geometry.")

        // Plot centers must enter the same shared-scene coordinate system as
        // the registered polygons; storing raw frame centers would corrupt
        // later map associations after camera movement.
        val registeredCurrentPlots = currentFramePlots.map { plot ->
            val sceneX = registration.transformX(plot.centerX)
            val sceneY = registration.transformY(plot.centerY)
            if (!sceneX.isFinite() || sceneX !in 0f..1f ||
                !sceneY.isFinite() || sceneY !in 0f..1f
            ) {
                return Result.Rejected("Registered plot center falls outside the shared scene.")
            }
            plot.copy(centerX = sceneX, centerY = sceneY)
        }

        val matchedIds = matched.currentIndexToId
        val matchedOldIds = matchedIds.values.toSet()
        val resultPlots = mutableListOf<FarmMapPlot>()
        val resultPolygons = linkedMapOf<String, List<Pair<Float, Float>>>()
        previous.plots.forEach { old ->
            val currentIndex = matchedIds.entries.firstOrNull { it.value == old.id }?.key
            if (currentIndex != null) {
                resultPlots += registeredCurrentPlots[currentIndex].copy(id = old.id)
                resultPolygons[old.id] = matched.transformedCurrentPolygons[currentIndex].vertices
            } else if (capturedAtMillis - old.lastSeenMillis <= retentionMillis) {
                resultPlots += old
                resultPolygons[old.id] = previousPolygonsById.getValue(old.id)
            }
        }

        var nextId = (previous.plots.mapNotNull {
            it.id.removePrefix("plot-").toIntOrNull()
        }.maxOrNull() ?: 0) + 1
        registeredCurrentPlots.forEachIndexed { index, detection ->
            if (index !in matched.currentIndexToId) {
                var id = "plot-$nextId"
                while (resultPlots.any { it.id == id }) {
                    nextId++
                    id = "plot-$nextId"
                }
                resultPlots += detection.copy(id = id)
                resultPolygons[id] = matched.transformedCurrentPolygons[index].vertices
                nextId++
            }
        }

        // Keep the set used for explicitness and guard against accidental duplicate IDs.
        if (matchedOldIds.size != matchedIds.size ||
            resultPlots.map { it.id }.distinct().size != resultPlots.size
        ) {
            return Result.Rejected("Polygon association produced duplicate stable identities.")
        }
        if (resultPolygons.keys != resultPlots.map { it.id }.toSet()) {
            return Result.Rejected("Updated polygon geometry does not cover the resulting farm map.")
        }
        return Result.Accepted(
            snapshot = FarmMapSnapshot(
                plots = resultPlots,
                shopLandmarkSeen = previous.shopLandmarkSeen || shopLandmarkSeen,
                updatedAtMillis = capturedAtMillis
            ),
            polygonsById = resultPolygons
        )
    }
}
