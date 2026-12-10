package org.armadillo.mobile.core.session

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.armadillo.mobile.core.model.CommandPacket
import org.armadillo.mobile.core.model.CommandType
import org.armadillo.mobile.core.transport.FaultSimulationConfig
import org.armadillo.mobile.core.transport.PacketLogger
import org.armadillo.mobile.core.transport.ReplayTransportClient
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.math.abs

@OptIn(ExperimentalCoroutinesApi::class)
class SessionRepositoryTest {

    private fun assertPoseWithinTolerance(
        expectedX: Double,
        expectedY: Double,
        expectedHeadingDeg: Double,
        actualX: Double,
        actualY: Double,
        actualHeadingDeg: Double,
        tolerance: Double = 0.005
    ) {
        assertEquals(expectedX, actualX, tolerance, "X position mismatch")
        assertEquals(expectedY, actualY, tolerance, "Y position mismatch")
        var headingDiff = abs(expectedHeadingDeg - actualHeadingDeg) % 360.0
        if (headingDiff > 180.0) headingDiff = 360.0 - headingDiff
        assertEquals(0.0, headingDiff, 0.5, "Heading mismatch: expected $expectedHeadingDeg, got $actualHeadingDeg")
    }

    private fun loadGoldenSessionFile(name: String): String {
        val candidates = listOf(
            File("../../Mapping/golden_sessions/$name"),
            File("../Mapping/golden_sessions/$name"),
            File("Mapping/golden_sessions/$name"),
            File("../../../Mapping/golden_sessions/$name")
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: throw IllegalArgumentException("Could not find golden session $name in candidate paths")
        return file.readText(Charsets.UTF_8)
    }

    @Test
    fun testReplayStraightLine() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val scope = TestScope(testDispatcher)

        val json = loadGoldenSessionFile("straight_line.json")
        val client = ReplayTransportClient.fromGoldenSessionJson(json, speedMultiplier = 0.0, scope = scope)
        val repository = SessionRepository(client, scope = scope)

        repository.connect()
        scope.advanceUntilIdle()

        val state = repository.appState.value
        assertNotNull(state.latestState)
        assertPoseWithinTolerance(
            0.5, 0.0, 0.0,
            state.latestState!!.position.x_m,
            state.latestState!!.position.y_m,
            state.latestState!!.heading_deg
        )
        assertEquals(6, state.pathPoints.size)
        assertEquals(6L, state.stats.accepted)
        assertEquals(0L, state.stats.duplicate)
    }

    @Test
    fun testReplayNinetyDegreeTurn() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val scope = TestScope(testDispatcher)

        val json = loadGoldenSessionFile("ninety_degree_turn.json")
        val client = ReplayTransportClient.fromGoldenSessionJson(json, speedMultiplier = 0.0, scope = scope)
        val repository = SessionRepository(client, scope = scope)

        repository.connect()
        scope.advanceUntilIdle()

        val state = repository.appState.value
        assertNotNull(state.latestState)
        assertPoseWithinTolerance(
            0.2, 0.204, 90.0,
            state.latestState!!.position.x_m,
            state.latestState!!.position.y_m,
            state.latestState!!.heading_deg
        )
    }

    @Test
    fun testReplaySTurn() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val scope = TestScope(testDispatcher)

        val json = loadGoldenSessionFile("s_turn.json")
        val client = ReplayTransportClient.fromGoldenSessionJson(json, speedMultiplier = 0.0, scope = scope)
        val repository = SessionRepository(client, scope = scope)

        repository.connect()
        scope.advanceUntilIdle()

        val state = repository.appState.value
        assertNotNull(state.latestState)
        assertPoseWithinTolerance(
            0.315, -0.07, 315.0,
            state.latestState!!.position.x_m,
            state.latestState!!.position.y_m,
            state.latestState!!.heading_deg
        )
    }

    @Test
    fun testReplayStopStart() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val scope = TestScope(testDispatcher)

        val json = loadGoldenSessionFile("stop_start.json")
        val client = ReplayTransportClient.fromGoldenSessionJson(json, speedMultiplier = 0.0, scope = scope)
        val repository = SessionRepository(client, scope = scope)

        repository.connect()
        scope.advanceUntilIdle()

        val state = repository.appState.value
        assertNotNull(state.latestState)
        assertPoseWithinTolerance(
            0.4, 0.0, 0.0,
            state.latestState!!.position.x_m,
            state.latestState!!.position.y_m,
            state.latestState!!.heading_deg
        )
    }

    @Test
    fun testReplayLandmarkReset() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val scope = TestScope(testDispatcher)

        val json = loadGoldenSessionFile("landmark_reset.json")
        val client = ReplayTransportClient.fromGoldenSessionJson(json, speedMultiplier = 0.0, scope = scope)
        val repository = SessionRepository(client, scope = scope)

        repository.connect()
        scope.advanceUntilIdle()

        val state = repository.appState.value
        assertNotNull(state.latestState)
        assertPoseWithinTolerance(
            0.2, 0.1, 90.0,
            state.latestState!!.position.x_m,
            state.latestState!!.position.y_m,
            state.latestState!!.heading_deg
        )
        assertEquals(1, state.landmarks.size)
        assertEquals("LM-01", state.landmarks[0].id)
    }

    @Test
    fun testFaultInjectionInPipeline() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val scope = TestScope(testDispatcher)

        val json = loadGoldenSessionFile("straight_line.json")
        val fault = FaultSimulationConfig(
            duplicateIndices = setOf(0), // duplicate packet 0
            malformedInjections = mapOf(1 to "BAD_CORRUPTED_JSON"),
            reorderedPairs = listOf(3 to 4) // swap sequence 3 and 4 -> sequence 4 arrives before 3
        )

        val logger = PacketLogger()
        val client = ReplayTransportClient.fromGoldenSessionJson(
            jsonArrayString = json,
            speedMultiplier = 0.0,
            faultConfig = fault,
            scope = scope
        )
        val repository = SessionRepository(client, logger = logger, scope = scope)

        repository.connect()
        scope.advanceUntilIdle()

        val state = repository.appState.value
        // Duplicates ignored, malformed recorded, out of order recorded
        assertTrue(state.stats.duplicate >= 1, "Expected duplicate counter >= 1, got ${state.stats.duplicate}")
        assertTrue(state.stats.malformed >= 1, "Expected malformed counter >= 1, got ${state.stats.malformed}")
        assertTrue(state.stats.outOfOrder >= 1, "Expected out of order counter >= 1, got ${state.stats.outOfOrder}")

        // Test sending command
        val cmd = CommandPacket(sequence = 0, timestamp_ms = 1000, command = CommandType.STOP)
        repository.sendCommand(cmd)
        assertTrue(logger.entries.any { it.dir == "tx" && it.raw.contains("STOP") })
    }

    @Test
    fun testReplayGoldenSessionsWithLoop_faultCountersStayZero() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val scope = TestScope(testDispatcher)

        val goldenFiles = listOf(
            "straight_line.json",
            "ninety_degree_turn.json",
            "s_turn.json",
            "stop_start.json",
            "landmark_reset.json"
        )

        for (filename in goldenFiles) {
            val json = loadGoldenSessionFile(filename)
            val client = ReplayTransportClient.fromGoldenSessionJson(
                jsonArrayString = json,
                speedMultiplier = 10.0,
                loop = true,
                scope = scope
            )
            val repository = SessionRepository(client, scope = scope)

            repository.connect()
            // Advance time for 2 loops (each session is ~5-10s at 10x speed)
            testScheduler.advanceTimeBy(5000)

            repository.disconnect()
            testScheduler.advanceUntilIdle()

            val state = repository.appState.value
            assertEquals(
                0L, state.stats.duplicate,
                "Duplicate count for $filename with loop must be 0, but was ${state.stats.duplicate}"
            )
            assertEquals(
                0L, state.stats.outOfOrder,
                "Out-of-order count for $filename with loop must be 0, but was ${state.stats.outOfOrder}"
            )
            assertEquals(
                0L, state.stats.malformed,
                "Malformed count for $filename with loop must be 0, but was ${state.stats.malformed}"
            )
        }
    }

    @Test
    fun testStreamTransportCannotFabricateLocalMotionOrLandmarks() = runTest {
        val scope = TestScope(StandardTestDispatcher(testScheduler))
        val streamClient = org.armadillo.mobile.core.transport.StreamTransportClient(
            host = "127.0.0.1",
            port = 8080,
            scope = scope
        )
        val repository = SessionRepository(streamClient, scope = scope)

        // Seed one state packet through a replay packet or simulate inbound state by temporarily observing replay
        // Easier: emit directly? _inboundPackets is private on StreamTransportClient, so test no-op directly on empty & confirm with addLocalLandmark
        repository.addLocalLandmark(
            org.armadillo.mobile.core.model.LandmarkAppliedEvent(
                name = "Fake",
                id = "LM-FAKE",
                x_m = 1.0,
                y_m = 2.0,
                correction_m = 0.0
            )
        )
        repository.applyManualMotion(CommandType.FORWARD, 0.5)
        scope.advanceUntilIdle()

        assertTrue(repository.appState.value.landmarks.isEmpty())
        assertTrue(repository.appState.value.pathPoints.isEmpty())
        assertNull(repository.appState.value.latestState)
    }
}
