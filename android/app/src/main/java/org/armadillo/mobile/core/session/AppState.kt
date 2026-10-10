package org.armadillo.mobile.core.session

import kotlinx.serialization.json.JsonElement
import org.armadillo.mobile.core.model.HazardData
import org.armadillo.mobile.core.model.LandmarkAppliedEvent
import org.armadillo.mobile.core.model.PositionM
import org.armadillo.mobile.core.model.StatePacket
import org.armadillo.mobile.core.packet.PacketStats
import org.armadillo.mobile.core.transport.LinkEvent

data class AppState(
    val linkEvent: LinkEvent = LinkEvent.Disconnected(),
    val latestState: StatePacket? = null,
    val pathPoints: List<PositionM> = emptyList(),
    val landmarks: List<LandmarkAppliedEvent> = emptyList(),
    val hazards: List<HazardData> = emptyList(),
    val telemetry: Map<String, JsonElement> = emptyMap(),
    val stats: PacketStats = PacketStats()
)
