package org.armadillo.mobile.core.connection

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.armadillo.mobile.core.model.StatePacket
import org.armadillo.mobile.core.session.SessionRepository
import org.armadillo.mobile.core.transport.LinkEvent
import org.armadillo.mobile.core.transport.ReplayTransportClient
import org.armadillo.mobile.core.transport.TransportClient
import kotlin.math.min

enum class ConnectionState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    STALE,
    REPLAY_FINISHED
}

class ConnectionStateMachine(
    transportClient: TransportClient,
    val sessionRepository: SessionRepository,
    var staleTimeoutMs: Long = 1500L,
    var autoReconnectEnabled: Boolean = true,
    var initialBackoffMs: Long = 500L,
    var maxBackoffMs: Long = 2500L,
    var enableTicker: Boolean = true,
    val clock: () -> Long = { System.currentTimeMillis() },
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
) {
    var transportClient: TransportClient = transportClient

    private val _connectionState = MutableStateFlow(ConnectionState.DISCONNECTED)
    val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    private val _alerts = MutableStateFlow<List<SystemAlert>>(emptyList())
    val alerts: StateFlow<List<SystemAlert>> = _alerts.asStateFlow()

    private var lastStatePacketReceivedTimeMs: Long? = null
    private var lastObservedSequence: Long? = null
    private var connectionEstablishedTimeMs: Long? = null
    private var currentBackoffMs: Long = initialBackoffMs

    private var reconnectJob: Job? = null
    private var linkJob: Job? = null
    private var tickerJob: Job? = null
    private var lastSeenHazardCount = 0

    val isStale: Boolean
        get() = _connectionState.value == ConnectionState.STALE

    val ageOfLastFixMs: Long
        get() {
            val last = lastStatePacketReceivedTimeMs
            return if (last != null) {
                clock() - last
            } else {
                val conn = connectionEstablishedTimeMs
                if (conn != null) clock() - conn else 0L
            }
        }

    init {
        // 1. Observe link events
        setTransport(transportClient)

        // 2. Observe AppState from SessionRepository
        scope.launch {
            sessionRepository.appState.collect { state ->
                handleAppStateUpdate(state.latestState)
                handleStatsUpdate(state.stats)
                handleHazardsUpdate(state.hazards)
            }
        }

        // 3. Periodic staleness ticker
        if (enableTicker) {
            tickerJob = scope.launch {
                while (isActive) {
                    checkStaleness()
                    delay(200L)
                }
            }
        }
    }

    fun setTransport(newClient: TransportClient) {
        transportClient = newClient
        linkJob?.cancel()
        linkJob = scope.launch {
            newClient.linkEvents.collect { event ->
                handleLinkEvent(event)
            }
        }
    }

    private suspend fun handleLinkEvent(event: LinkEvent) {
        when (event) {
            is LinkEvent.Connecting -> {
                reconnectJob?.cancel()
                _connectionState.value = ConnectionState.CONNECTING
            }
            is LinkEvent.Connected -> {
                reconnectJob?.cancel()
                currentBackoffMs = initialBackoffMs
                connectionEstablishedTimeMs = clock()
                lastObservedSequence = null
                _connectionState.value = ConnectionState.CONNECTED
                removeAlertsOfType<SystemAlert.LinkLost>()
                addAlert(SystemAlert.SequenceReset("Link reconnected — sequence gate reset to 0", clock()))
            }
            is LinkEvent.Disconnected, is LinkEvent.Error -> {
                val reason = when (event) {
                    is LinkEvent.Disconnected -> event.reason
                    is LinkEvent.Error -> event.message
                    else -> null
                }
                _connectionState.value = ConnectionState.DISCONNECTED
                connectionEstablishedTimeMs = null
                addAlert(SystemAlert.LinkLost(reason, clock()))

                if (autoReconnectEnabled) {
                    scheduleReconnect()
                }
            }
        }
    }

    private fun handleAppStateUpdate(latestState: StatePacket?) {
        if (latestState != null) {
            if (lastObservedSequence == null || latestState.sequence != lastObservedSequence) {
                lastObservedSequence = latestState.sequence
                lastStatePacketReceivedTimeMs = clock()

                if (_connectionState.value == ConnectionState.STALE) {
                    _connectionState.value = ConnectionState.CONNECTED
                    removeAlertsOfType<SystemAlert.StalePosition>()
                }
            }
        }
    }

    private fun handleStatsUpdate(stats: org.armadillo.mobile.core.packet.PacketStats) {
        if (stats.malformed > 0 || stats.duplicate > 0 || stats.outOfOrder > 0) {
            val alert = SystemAlert.RisingCounters(
                malformed = stats.malformed,
                duplicate = stats.duplicate,
                outOfOrder = stats.outOfOrder,
                timestampMs = clock()
            )
            updateOrAddAlert(alert) { it is SystemAlert.RisingCounters }
        }

        if (stats.unknownVersion > 0) {
            val alert = SystemAlert.SchemaVersionWarning(
                foundVersion = null,
                timestampMs = clock()
            )
            updateOrAddAlert(alert) { it is SystemAlert.SchemaVersionWarning }
        }
    }

    private fun handleHazardsUpdate(hazards: List<org.armadillo.mobile.core.model.HazardData>) {
        if (hazards.size < lastSeenHazardCount) {
            lastSeenHazardCount = hazards.size
        }
        if (hazards.size > lastSeenHazardCount) {
            for (i in lastSeenHazardCount until hazards.size) {
                val hz = hazards[i]
                addHazardAlert(
                    SystemAlert.HazardReceived(
                        hazardClass = hz.hazardClass,
                        confidence = hz.confidence,
                        x_m = hz.x_m,
                        y_m = hz.y_m,
                        timestampMs = clock()
                    )
                )
            }
            lastSeenHazardCount = hazards.size
        }
    }

    fun checkStaleness() {
        checkAlertTimeouts()

        val isReplay = transportClient is ReplayTransportClient
        val isReplayFinished = isReplay && (transportClient as ReplayTransportClient).isFinished

        if (isReplayFinished) {
            if (_connectionState.value != ConnectionState.REPLAY_FINISHED) {
                _connectionState.value = ConnectionState.REPLAY_FINISHED
                removeAlertsOfType<SystemAlert.StalePosition>()
            }
            return
        }

        val currentConn = _connectionState.value
        if (currentConn == ConnectionState.CONNECTED) {
            val age = ageOfLastFixMs
            if (age > staleTimeoutMs) {
                _connectionState.value = ConnectionState.STALE
                addAlert(SystemAlert.StalePosition(ageMs = age, timestampMs = clock()))
            }
        } else if (currentConn == ConnectionState.STALE || currentConn == ConnectionState.REPLAY_FINISHED) {
            val age = ageOfLastFixMs
            if (age <= staleTimeoutMs && lastStatePacketReceivedTimeMs != null) {
                _connectionState.value = ConnectionState.CONNECTED
                removeAlertsOfType<SystemAlert.StalePosition>()
            }
        }
    }

    fun checkAlertTimeouts() {
        val now = clock()
        _alerts.update { current ->
            current.filterNot { alert ->
                alert is SystemAlert.SequenceReset && (now - alert.timestampMs >= 5000L)
            }
        }
    }

    private fun scheduleReconnect() {
        val current = _connectionState.value
        if (current == ConnectionState.CONNECTED || current == ConnectionState.CONNECTING) {
            return
        }
        if (reconnectJob?.isActive == true) {
            return
        }
        reconnectJob = scope.launch {
            val backoff = currentBackoffMs
            currentBackoffMs = min(currentBackoffMs * 2, maxBackoffMs)
            delay(backoff)
            if (isActive && _connectionState.value == ConnectionState.DISCONNECTED) {
                transportClient.connect()
            }
        }
    }

    private fun addAlert(alert: SystemAlert) {
        _alerts.update { current ->
            current + alert
        }
    }

    private fun hazardKey(alert: SystemAlert.HazardReceived): String =
        "${alert.hazardClass.lowercase()}:${kotlin.math.round(alert.x_m * 100.0).toLong()}:${kotlin.math.round(alert.y_m * 100.0).toLong()}"

    private fun addHazardAlert(alert: SystemAlert.HazardReceived) {
        val key = hazardKey(alert)
        _alerts.update { current ->
            val deduped = current.filterNot { existing ->
                existing is SystemAlert.HazardReceived && hazardKey(existing) == key
            }
            val updated = deduped + alert
            val hazardAlerts = updated.filterIsInstance<SystemAlert.HazardReceived>()
            if (hazardAlerts.size <= MAX_HAZARD_ALERTS) {
                updated
            } else {
                var toDrop = hazardAlerts.size - MAX_HAZARD_ALERTS
                updated.filter { item ->
                    if (item is SystemAlert.HazardReceived && toDrop > 0) {
                        toDrop--
                        false
                    } else {
                        true
                    }
                }
            }
        }
    }

    companion object {
        const val MAX_HAZARD_ALERTS = 20
    }

    private inline fun <reified T : SystemAlert> removeAlertsOfType() {
        _alerts.update { current ->
            current.filterNot { it is T }
        }
    }

    private fun updateOrAddAlert(alert: SystemAlert, predicate: (SystemAlert) -> Boolean) {
        _alerts.update { current ->
            val filtered = current.filterNot(predicate)
            filtered + alert
        }
    }

    fun dismissAlert(alert: SystemAlert) {
        _alerts.update { current ->
            current - alert
        }
    }

    fun clearAlerts() {
        _alerts.value = emptyList()
    }

    fun onSessionReset(reason: String = "Operator started new session") {
        lastObservedSequence = null
        lastStatePacketReceivedTimeMs = null
        lastSeenHazardCount = 0
        sessionRepository.startNewSession()
        addAlert(SystemAlert.SequenceReset(reason = reason, timestampMs = clock()))
    }

    suspend fun manualConnect() {
        reconnectJob?.cancel()
        transportClient.connect()
    }

    suspend fun manualDisconnect() {
        reconnectJob?.cancel()
        transportClient.disconnect()
    }

    fun stop() {
        tickerJob?.cancel()
        reconnectJob?.cancel()
    }
}
