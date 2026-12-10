package org.armadillo.mobile.core.session

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.armadillo.mobile.core.model.*
import org.armadillo.mobile.core.packet.*
import org.armadillo.mobile.core.transport.LinkEvent
import org.armadillo.mobile.core.transport.PacketLogger
import org.armadillo.mobile.core.transport.ReplayTransportClient
import org.armadillo.mobile.core.transport.TransportClient

import kotlinx.coroutines.Job

class SessionRepository(
    transportClient: TransportClient,
    val parser: PacketParser = PacketParser(),
    val sequenceGate: SequenceGate = SequenceGate(),
    val logger: PacketLogger? = null,
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
) {
    var transportClient: TransportClient = transportClient
        private set

    private val _appState = MutableStateFlow(AppState(stats = sequenceGate.stats.copy()))
    val appState: StateFlow<AppState> = _appState.asStateFlow()

    private val sessionLock = Any()
    private var pendingSessionReset = false

    private var linkJob: Job? = null
    private var packetJob: Job? = null

    init {
        setTransport(transportClient)
    }

    fun setTransport(newClient: TransportClient) {
        transportClient = newClient
        linkJob?.cancel()
        packetJob?.cancel()
        synchronized(sessionLock) {
            pendingSessionReset = true
        }

        if (newClient is ReplayTransportClient) {
            newClient.onLoopRestart = {
                startNewSession()
            }
        }

        linkJob = scope.launch {
            newClient.linkEvents.collect { event ->
                when (event) {
                    is LinkEvent.Connecting -> {
                        synchronized(sessionLock) {
                            startNewSessionLocked()
                            pendingSessionReset = false
                        }
                        _appState.update { it.copy(linkEvent = event) }
                    }
                    is LinkEvent.Connected -> {
                        synchronized(sessionLock) {
                            if (pendingSessionReset) {
                                startNewSessionLocked()
                                pendingSessionReset = false
                            }
                        }
                        _appState.update { it.copy(linkEvent = event) }
                    }
                    else -> {
                        synchronized(sessionLock) {
                            pendingSessionReset = true
                        }
                        _appState.update { it.copy(linkEvent = event) }
                    }
                }
            }
        }

        packetJob = scope.launch {
            newClient.inboundPackets.collect { raw ->
                processInboundRawPacket(raw)
            }
        }
    }

    private fun processInboundRawPacket(raw: String) = synchronized(sessionLock) {
        if (raw == "__SESSION_RESET__") {
            startNewSessionLocked()
            pendingSessionReset = false
            return
        }
        if (pendingSessionReset) {
            startNewSessionLocked()
            pendingSessionReset = false
        }

        when (val result = parser.parse(raw)) {
            is ParseResult.MalformedJson -> {
                sequenceGate.recordMalformed()
                logger?.logInbound(raw, false, "malformed: ${result.error}")
                _appState.update { it.copy(stats = sequenceGate.stats.copy()) }
            }
            is ParseResult.ProtocolMismatch -> {
                sequenceGate.recordUnknownVersion()
                logger?.logInbound(raw, false, "protocol_mismatch: ${result.foundVersion}")
                _appState.update { it.copy(stats = sequenceGate.stats.copy()) }
            }
            is ParseResult.InvalidData -> {
                sequenceGate.recordMalformed()
                logger?.logInbound(raw, false, "invalid_data: ${result.error}")
                _appState.update { it.copy(stats = sequenceGate.stats.copy()) }
            }
            is ParseResult.Success -> {
                val packet = result.packet
                when (sequenceGate.check(packet.sequence)) {
                    SequenceGateResult.DUPLICATE -> {
                        logger?.logInbound(raw, false, "duplicate")
                        _appState.update { it.copy(stats = sequenceGate.stats.copy()) }
                    }
                    SequenceGateResult.OUT_OF_ORDER -> {
                        logger?.logInbound(raw, false, "out_of_order")
                        _appState.update { it.copy(stats = sequenceGate.stats.copy()) }
                    }
                    SequenceGateResult.ACCEPTED -> {
                        logger?.logInbound(raw, true)
                        _appState.update { current ->
                            when (packet) {
                                is StatePacket -> current.copy(
                                    latestState = packet,
                                    pathPoints = current.pathPoints + packet.position,
                                    stats = sequenceGate.stats.copy()
                                )
                                is EventPacket -> current.copy(
                                    landmarks = current.landmarks + packet.event,
                                    stats = sequenceGate.stats.copy()
                                )
                                is HazardPacket -> current.copy(
                                    hazards = current.hazards + packet.hazard,
                                    stats = sequenceGate.stats.copy()
                                )
                                is TelemetryPacket -> current.copy(
                                    telemetry = current.telemetry + packet.telemetry,
                                    stats = sequenceGate.stats.copy()
                                )
                                is CommandPacket -> current.copy(
                                    stats = sequenceGate.stats.copy()
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    fun stop() {
        linkJob?.cancel()
        linkJob = null
        packetJob?.cancel()
        packetJob = null
    }

    suspend fun connect() = kotlinx.coroutines.withContext(Dispatchers.IO) {
        transportClient.connect()
    }

    suspend fun disconnect() = kotlinx.coroutines.withContext(Dispatchers.IO) {
        transportClient.disconnect()
    }

    suspend fun sendCommand(commandPacket: CommandPacket): Boolean = kotlinx.coroutines.withContext(Dispatchers.IO) {
        logger?.logOutbound(commandPacket)
        transportClient.send(commandPacket)
    }

    fun startNewSession() = synchronized(sessionLock) {
        startNewSessionLocked()
        pendingSessionReset = false
    }

    private fun startNewSessionLocked() {
        sequenceGate.startNewSession()
        _appState.value = AppState(
            linkEvent = _appState.value.linkEvent,
            stats = sequenceGate.stats.copy()
        )
    }

    /** Adds an operator landmark locally; hard-gated to ReplayTransportClient only. */
    fun addLocalLandmark(event: LandmarkAppliedEvent) {
        if (transportClient !is org.armadillo.mobile.core.transport.ReplayTransportClient) return
        _appState.update { current -> current.copy(landmarks = current.landmarks + event) }
    }

    /** Applies one deterministic manual-control step; hard-gated to ReplayTransportClient only. */
    fun applyManualMotion(command: CommandType, stepMeters: Double = 0.1) {
        if (transportClient !is org.armadillo.mobile.core.transport.ReplayTransportClient) return
        val current = _appState.value.latestState ?: return
        val delta = when (command) {
            CommandType.FORWARD -> PositionM(stepMeters, 0.0)
            CommandType.REVERSE -> PositionM(-stepMeters, 0.0)
            CommandType.LEFT -> PositionM(0.0, stepMeters)
            CommandType.RIGHT -> PositionM(0.0, -stepMeters)
            else -> PositionM(0.0, 0.0)
        }
        if (delta.x_m == 0.0 && delta.y_m == 0.0) return
        val nextPosition = PositionM(
            x_m = current.position.x_m + delta.x_m,
            y_m = current.position.y_m + delta.y_m
        )
        _appState.update { state ->
            val next = current.copy(
                // Manual demo motion is local UI state; do not advance the transport sequence.
                sequence = current.sequence,
                timestamp_ms = System.currentTimeMillis(),
                position = nextPosition,
                distance_m = current.distance_m + stepMeters
            )
            state.copy(latestState = next, pathPoints = state.pathPoints + nextPosition)
        }
    }
}
