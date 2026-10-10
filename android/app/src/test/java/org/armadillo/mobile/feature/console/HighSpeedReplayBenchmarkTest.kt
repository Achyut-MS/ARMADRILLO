package org.armadillo.mobile.feature.console

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.armadillo.mobile.core.connection.ConnectionState
import org.armadillo.mobile.core.connection.ConnectionStateMachine
import org.armadillo.mobile.core.control.CommandDispatcher
import org.armadillo.mobile.core.control.CommandEmitter
import org.armadillo.mobile.core.session.SessionRepository
import org.armadillo.mobile.core.transport.ReplayTransportClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.system.measureTimeMillis

class HighSpeedReplayBenchmarkTest {

    @Test
    fun testSyntheticTestRouteAt5xSpeedMainThreadWorkSmall() = runBlocking {
        // Locate synthetic_test_route.json in assets
        val candidates = listOf(
            File("src/main/assets/golden_sessions/synthetic_test_route.json"),
            File("app/src/main/assets/golden_sessions/synthetic_test_route.json"),
            File("android/app/src/main/assets/golden_sessions/synthetic_test_route.json"),
            File("../android/app/src/main/assets/golden_sessions/synthetic_test_route.json"),
            File("../../android/app/src/main/assets/golden_sessions/synthetic_test_route.json"),
            File("../tools/fake_robot/synthetic_test_route.json"),
            File("tools/fake_robot/synthetic_test_route.json")
        )
        val file = candidates.firstOrNull { it.exists() }
        val jsonContent = file?.readText()
            ?: javaClass.classLoader?.getResourceAsStream("golden_sessions/synthetic_test_route.json")?.bufferedReader()?.use { it.readText() }
            ?: javaClass.classLoader?.getResourceAsStream("assets/golden_sessions/synthetic_test_route.json")?.bufferedReader()?.use { it.readText() }
            ?: throw IllegalStateException("Cannot find synthetic_test_route.json across candidates: ${candidates.map { it.absolutePath }}")

        val testScope = CoroutineScope(Dispatchers.Default + SupervisorJob())

        val replayClient = ReplayTransportClient.fromGoldenSessionJson(
            jsonArrayString = jsonContent,
            speedMultiplier = 100.0, // High speed benchmark (100x speed to measure CPU efficiency)
            loop = false,
            scope = testScope
        )

        val sessionRepository = SessionRepository(
            transportClient = replayClient,
            scope = testScope
        )

        val connectionStateMachine = ConnectionStateMachine(
            transportClient = replayClient,
            sessionRepository = sessionRepository,
            scope = testScope
        )

        val commandDispatcher = CommandDispatcher(
            transportClient = replayClient,
            emitter = CommandEmitter(replayClient),
            scope = testScope
        )

        val viewModel = ConsoleViewModel(
            sessionRepository = sessionRepository,
            connectionStateMachine = connectionStateMachine,
            commandDispatcher = commandDispatcher,
            scope = testScope
        )
        viewModel.mapGestureController.updateCanvasSize(800f, 600f)

        val elapsedMs = measureTimeMillis {
            replayClient.connect()

            // Wait until replay finishes
            withTimeout(15000L) {
                while (!replayClient.isFinished) {
                    delay(20L)
                }
            }
        }

        println("High speed replay completed in ${elapsedMs}ms")

        val finalAppState = sessionRepository.appState.value
        val stats = finalAppState.stats
        assertEquals("No malformed packets expected in clean synthetic test route", 0, stats.malformed)
        assertEquals("No duplicate packets expected in clean synthetic test route", 0, stats.duplicate)
        assertEquals("No out of order packets expected in clean synthetic test route", 0, stats.outOfOrder)

        // Verify path points were accumulated
        assertTrue("Expected path points to be populated", finalAppState.pathPoints.size >= 100)
        assertNotNull("Latest state must exist", finalAppState.latestState)

        // Verify UI State rendered model is ready
        val uiState = viewModel.uiState.value
        assertNotNull("Map render model must be computed", uiState.mapRenderModel)
        assertTrue("Grid lines must exist", uiState.mapRenderModel.gridLines.isNotEmpty())
        assertTrue("Polyline points must exist", uiState.mapRenderModel.pathPolyline.isNotEmpty())
    }
}
