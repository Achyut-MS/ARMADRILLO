package org.armadillo.mobile.feature.map

import org.armadillo.mobile.core.math.ScreenPoint
import org.armadillo.mobile.core.math.ViewportState
import org.armadillo.mobile.core.model.HazardData
import org.armadillo.mobile.core.session.AppState
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class HazardClustererTest {

    @Test
    fun testHazardsFarApartDoNotCluster() {
        val hazards = listOf(
            HazardMarkerRender(
                screenPosition = ScreenPoint(100f, 100f),
                hazardClass = "crack",
                isKnownClass = true,
                labelText = "CRACK (90%)",
                confidence = 0.90,
                color = MapColor.HazardAlert
            ),
            HazardMarkerRender(
                screenPosition = ScreenPoint(300f, 300f),
                hazardClass = "debris",
                isKnownClass = true,
                labelText = "DEBRIS (85%)",
                confidence = 0.85,
                color = MapColor.HazardAlert
            )
        )

        val clusters = HazardClusterer.cluster(hazards, clusterRadiusPx = 36f)
        assertEquals(2, clusters.size)
        assertFalse(clusters[0].isCluster)
        assertEquals(1, clusters[0].count)
        assertEquals(100f, clusters[0].centerScreenPosition.x)

        assertFalse(clusters[1].isCluster)
        assertEquals(1, clusters[1].count)
        assertEquals(300f, clusters[1].centerScreenPosition.x)
    }

    @Test
    fun testNearbyHazardsClusterAtCentroidWithCountBadge() {
        val hazards = listOf(
            HazardMarkerRender(
                screenPosition = ScreenPoint(100f, 100f),
                hazardClass = "crack",
                isKnownClass = true,
                labelText = "CRACK (90%)",
                confidence = 0.90,
                color = MapColor.HazardAlert
            ),
            HazardMarkerRender(
                screenPosition = ScreenPoint(110f, 105f),
                hazardClass = "H2S",
                isKnownClass = true,
                isSimulated = true,
                labelText = "[SIMULATED] H2S (95%)",
                confidence = 0.95,
                color = MapColor.HazardAlert
            ),
            HazardMarkerRender(
                screenPosition = ScreenPoint(105f, 110f),
                hazardClass = "debris",
                isKnownClass = true,
                labelText = "DEBRIS (80%)",
                confidence = 0.80,
                color = MapColor.HazardAlert
            )
        )

        val clusters = HazardClusterer.cluster(hazards, clusterRadiusPx = 36f)
        assertEquals(1, clusters.size)
        val cluster = clusters[0]

        assertTrue(cluster.isCluster)
        assertEquals(3, cluster.count)
        assertEquals(105f, cluster.centerScreenPosition.x, 1e-3f)
        assertEquals(105f, cluster.centerScreenPosition.y, 1e-3f)
        assertTrue(cluster.isSimulated)
        assertEquals("[SIMULATED] 3 HAZARDS", cluster.badgeLabel)
        assertEquals(3, cluster.hazards.size)
    }

    @Test
    fun testClusteringExpandsOnZoomWithoutAlteringStoredHazards() {
        val storedHazards = listOf(
            HazardData(hazardClass = "crack", confidence = 0.90, x_m = 1.0, y_m = 0.0),
            HazardData(hazardClass = "debris", confidence = 0.85, x_m = 1.2, y_m = 0.0) // 0.2m separation
        )
        val appState = AppState(hazards = storedHazards)

        // 1. Low zoom: scale = 50 px/m -> screen distance = 0.2m * 50 = 10px <= 36px -> Clustered
        val lowZoomViewport = ViewportState(scalePxPerM = 50f, canvasWidthPx = 800f, canvasHeightPx = 600f)
        val lowZoomModel = MapRenderer.generateRenderModel(appState, lowZoomViewport)

        assertEquals(1, lowZoomModel.clusteredHazards.size, "Should cluster at low zoom")
        assertTrue(lowZoomModel.clusteredHazards[0].isCluster)
        assertEquals(2, lowZoomModel.clusteredHazards[0].count)

        // 2. High zoom: scale = 300 px/m -> screen distance = 0.2m * 300 = 60px > 36px -> Expanded
        val highZoomViewport = ViewportState(scalePxPerM = 300f, canvasWidthPx = 800f, canvasHeightPx = 600f)
        val highZoomModel = MapRenderer.generateRenderModel(appState, highZoomViewport)

        assertEquals(2, highZoomModel.clusteredHazards.size, "Should expand at high zoom")
        assertFalse(highZoomModel.clusteredHazards[0].isCluster)
        assertFalse(highZoomModel.clusteredHazards[1].isCluster)

        // 3. Stored hazards in AppState are never altered
        assertEquals(2, appState.hazards.size)
        assertEquals(1.0, appState.hazards[0].x_m)
        assertEquals(1.2, appState.hazards[1].x_m)
    }
}
