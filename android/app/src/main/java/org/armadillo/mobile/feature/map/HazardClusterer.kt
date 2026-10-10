package org.armadillo.mobile.feature.map

import org.armadillo.mobile.core.math.ScreenPoint

data class ClusteredHazardRender(
    val centerScreenPosition: ScreenPoint,
    val count: Int,
    val isCluster: Boolean,
    val hazards: List<HazardMarkerRender>,
    val badgeLabel: String,
    val dominantColor: MapColor,
    val isSimulated: Boolean = false
)

object HazardClusterer {
    /**
     * Pure function that clusters screen-space hazard markers if their Euclidean distance in pixels
     * is <= [clusterRadiusPx].
     * Never alters the stored hazards or underlying metric coordinates.
     */
    fun cluster(
        hazards: List<HazardMarkerRender>,
        clusterRadiusPx: Float = 36f,
        expandedClusterIndices: Set<Int> = emptySet()
    ): List<ClusteredHazardRender> {
        if (hazards.isEmpty()) return emptyList()

        val visited = BooleanArray(hazards.size)
        val result = mutableListOf<ClusteredHazardRender>()

        for (i in hazards.indices) {
            if (visited[i]) continue
            visited[i] = true

            val current = hazards[i]
            val group = mutableListOf(current)

            if (!expandedClusterIndices.contains(i)) {
                for (j in (i + 1) until hazards.size) {
                    if (visited[j]) continue
                    val other = hazards[j]
                    val dx = current.screenPosition.x - other.screenPosition.x
                    val dy = current.screenPosition.y - other.screenPosition.y
                    val distSq = dx * dx + dy * dy
                    if (distSq <= clusterRadiusPx * clusterRadiusPx) {
                        visited[j] = true
                        group.add(other)
                    }
                }
            }

            if (group.size == 1) {
                val h = group[0]
                result.add(
                    ClusteredHazardRender(
                        centerScreenPosition = h.screenPosition,
                        count = 1,
                        isCluster = false,
                        hazards = group,
                        badgeLabel = h.labelText,
                        dominantColor = h.color,
                        isSimulated = h.isSimulated
                    )
                )
            } else {
                val avgX = group.map { it.screenPosition.x }.average().toFloat()
                val avgY = group.map { it.screenPosition.y }.average().toFloat()
                val anySim = group.any { it.isSimulated }
                val simPrefix = if (anySim) "[SIMULATED] " else ""
                val count = group.size

                result.add(
                    ClusteredHazardRender(
                        centerScreenPosition = ScreenPoint(avgX, avgY),
                        count = count,
                        isCluster = true,
                        hazards = group,
                        badgeLabel = "$simPrefix$count HAZARDS",
                        dominantColor = MapColor.HazardAlert,
                        isSimulated = anySim
                    )
                )
            }
        }

        return result
    }
}
