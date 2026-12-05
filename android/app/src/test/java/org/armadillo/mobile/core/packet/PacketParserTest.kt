package org.armadillo.mobile.core.packet

import org.armadillo.mobile.core.model.*
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.io.File
import kotlinx.serialization.json.JsonPrimitive

class PacketParserTest {
    private val parser = PacketParser()

    @Test
    fun testGoldenSessions() {
        try {
            val gate = SequenceGate()
            val dir = File("src/main/assets/golden_sessions").takeIf { it.exists() }
                ?: File("app/src/main/assets/golden_sessions").takeIf { it.exists() }
                ?: File("../../Mapping/golden_sessions")
            assertTrue(dir.exists(), "golden_sessions directory must exist at ${dir.absolutePath}")
            val files = dir.listFiles { f -> f.extension == "json" }
            assertNotNull(files)
            assertTrue(files!!.isNotEmpty())

            var totalParsed = 0
            for (file in files) {
                // skip drift_report and synthetic stress route as they are not golden sessions
                if (file.name == "drift_report.json" || file.name == "synthetic_test_route.json") continue
                
                gate.startNewSession()
                val raw = file.readText(Charsets.UTF_8)
                val results = parser.parseGoldenSessionArray(raw)
                assertTrue(results.isNotEmpty(), "File ${file.name} empty")
                
                for (res in results) {
                    assertTrue(res is ParseResult.Success, "Expected Success for ${file.name}, got $res")
                    val packet = (res as ParseResult.Success).packet
                    val gateRes = gate.check(packet.sequence)
                    assertEquals(SequenceGateResult.ACCEPTED, gateRes, "Sequence rejected in ${file.name}")
                    totalParsed++
                }
            }
            assertTrue(totalParsed > 0)
        } catch (e: Throwable) {
            System.err.println("FAIL_GOLDEN: ${e.message}")
            e.printStackTrace()
            throw e
        }
    }

    @Test
    fun testMalformedJson() {
        val res1 = parser.parse("123")
        assertTrue(res1 is ParseResult.MalformedJson)
        val res2 = parser.parse("""{"v": 1, "type": "state"""") 
        assertTrue(res2 is ParseResult.MalformedJson)
    }
    
    @Test
    fun testMissingField() {
        val res = parser.parse("""{"v": 1, "type": "state", "sequence": 0, "timestamp_ms": 1, "heading_deg": 0.0, "distance_m": 0.0}""")
        assertTrue(res is ParseResult.MalformedJson)
    }
    
    @Test
    fun testWrongType() {
        val res = parser.parse("""{"v": 1, "type": "state", "sequence": 0, "timestamp_ms": 1, "position": {"x_m": 0.0, "y_m": 0.0}, "heading_deg": "zero", "distance_m": 0.0}""")
        assertTrue(res is ParseResult.MalformedJson)
    }

    @Test
    fun testHeadingRange() {
        val res = parser.parse("""{"v": 1, "type": "state", "sequence": 0, "timestamp_ms": 1, "position": {"x_m": 0.0, "y_m": 0.0}, "heading_deg": 360.0, "distance_m": 0.0}""")
        assertTrue(res is ParseResult.InvalidData)
        val res2 = parser.parse("""{"v": 1, "type": "state", "sequence": 0, "timestamp_ms": 1, "position": {"x_m": 0.0, "y_m": 0.0}, "heading_deg": -1.0, "distance_m": 0.0}""")
        assertTrue(res2 is ParseResult.InvalidData)
    }

    @Test
    fun testNegativeDistance() {
        val res = parser.parse("""{"v": 1, "type": "state", "sequence": 0, "timestamp_ms": 1, "position": {"x_m": 0.0, "y_m": 0.0}, "heading_deg": 0.0, "distance_m": -0.1}""")
        assertTrue(res is ParseResult.InvalidData)
    }
    
    @Test
    fun testSequenceGateDuplicateAndOutOfOrder() {
        val gate = SequenceGate()
        gate.startNewSession()
        
        assertEquals(SequenceGateResult.ACCEPTED, gate.check(10))
        assertEquals(SequenceGateResult.DUPLICATE, gate.check(10))
        assertEquals(SequenceGateResult.OUT_OF_ORDER, gate.check(9))
        assertEquals(SequenceGateResult.ACCEPTED, gate.check(11))
        
        assertEquals(2, gate.stats.accepted)
        assertEquals(1, gate.stats.duplicate)
        assertEquals(1, gate.stats.outOfOrder)
        
        gate.startNewSession()
        assertEquals(SequenceGateResult.ACCEPTED, gate.check(5))
    }
    
    @Test
    fun testUnknownVersionWarns() {
        val res = parser.parse("""{"v": 2, "type": "state", "sequence": 0, "timestamp_ms": 1, "position": {"x_m": 0.0, "y_m": 0.0}, "heading_deg": 0.0, "distance_m": 0.0}""")
        assertTrue(res is ParseResult.ProtocolMismatch)
        assertEquals(2, (res as ParseResult.ProtocolMismatch).foundVersion)
    }
    
    @Test
    fun testUnknownHazardClassAndTelemetrySurvive() {
        val hazardJson = """{"v": 1, "type": "hazard", "sequence": 1, "timestamp_ms": 100, "hazard": {"class": "mutant_rat", "confidence": 0.99, "x_m": 1.0, "y_m": 2.0}}"""
        val hRes = parser.parse(hazardJson)
        assertTrue(hRes is ParseResult.Success)
        val hPacket = (hRes as ParseResult.Success).packet as HazardPacket
        assertEquals("mutant_rat", hPacket.hazard.hazardClass)
        
        val telemetryJson = """{"v": 1, "type": "telemetry", "sequence": 2, "timestamp_ms": 100, "telemetry": {"battery_v": 12.4, "status": "nominal"}}"""
        val tRes = parser.parse(telemetryJson)
        assertTrue(tRes is ParseResult.Success)
        val tPacket = (tRes as ParseResult.Success).packet as TelemetryPacket
        assertEquals(12.4, (tPacket.telemetry["battery_v"] as JsonPrimitive).content.toDouble(), 0.001)
        assertEquals("nominal", (tPacket.telemetry["status"] as JsonPrimitive).content)
    }
}
