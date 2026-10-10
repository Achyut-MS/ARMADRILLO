package org.armadillo.mobile.core.transport

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import org.armadillo.mobile.core.model.CommandPacket

class LogReplayClient(
    entries: List<LogEntry>,
    var speedMultiplier: Double = 1.0,
    var loop: Boolean = false,
    var faultConfig: FaultSimulationConfig = FaultSimulationConfig(),
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
) : TransportClient {

    private val rxEntries = entries.filter { it.dir == "rx" }
    private var preparedEntries = mutableListOf<LogEntry>()

    private val _inboundPackets = MutableSharedFlow<String>(extraBufferCapacity = 1000)
    override val inboundPackets: Flow<String> = _inboundPackets.asSharedFlow()

    private val _linkEvents = MutableStateFlow<LinkEvent>(LinkEvent.Disconnected())
    override val linkEvents: Flow<LinkEvent> = _linkEvents.asStateFlow()

    private val _sentCommands = mutableListOf<CommandPacket>()
    val sentCommands: List<CommandPacket> get() = _sentCommands.toList()

    private var replayJob: Job? = null
    private var currentIndex = 0

    private var isPausedInternal = false
    private var pauseSignal: CompletableDeferred<Unit>? = null

    val isPaused: Boolean get() = isPausedInternal

    init {
        prepareEntryList()
    }

    private fun prepareEntryList() {
        val list = rxEntries.toMutableList()
        for ((idx1, idx2) in faultConfig.reorderedPairs) {
            if (idx1 in list.indices && idx2 in list.indices) {
                val tmp = list[idx1]
                list[idx1] = list[idx2]
                list[idx2] = tmp
            }
        }
        preparedEntries = list
    }

    override suspend fun connect() {
        disconnect()
        _linkEvents.value = LinkEvent.Connecting
        _linkEvents.value = LinkEvent.Connected
        startReplayLoop()
    }

    override suspend fun disconnect() {
        replayJob?.cancelAndJoin()
        replayJob = null
        _linkEvents.value = LinkEvent.Disconnected("Disconnected by user")
    }

    override suspend fun send(commandPacket: CommandPacket): Boolean {
        _sentCommands.add(commandPacket)
        return true
    }

    fun pause() {
        isPausedInternal = true
        if (pauseSignal == null || pauseSignal?.isCompleted == true) {
            pauseSignal = CompletableDeferred()
        }
    }

    fun resume() {
        isPausedInternal = false
        pauseSignal?.complete(Unit)
        pauseSignal = null
    }

    fun seekToStart() {
        currentIndex = 0
    }

    private fun startReplayLoop() {
        replayJob = scope.launch {
            try {
                do {
                    while (currentIndex < preparedEntries.size && isActive) {
                        if (isPausedInternal) {
                            pauseSignal?.await()
                        }

                        val idx = currentIndex
                        val entry = preparedEntries[idx]
                        val raw = entry.raw

                        // Fault: malformed
                        faultConfig.malformedInjections[idx]?.let { malformedStr ->
                            _inboundPackets.emit(malformedStr)
                        }

                        // Fault: link drop
                        if (idx in faultConfig.linkDropIndices) {
                            _linkEvents.value = LinkEvent.Disconnected("Fault simulated link drop at index $idx")
                            val reconnectDelay = faultConfig.reconnectDelayMs
                            if (reconnectDelay != null) {
                                delay(reconnectDelay)
                                _linkEvents.value = LinkEvent.Connecting
                                _linkEvents.value = LinkEvent.Connected
                            } else {
                                return@launch
                            }
                        }

                        // Fault: stall
                        if (faultConfig.stallAtIndex == idx) {
                            awaitCancellation()
                        }

                        // Fault: drop
                        val isDropped = idx in faultConfig.dropIndices
                        if (!isDropped) {
                            _inboundPackets.emit(raw)

                            // Fault: duplicate
                            if (idx in faultConfig.duplicateIndices) {
                                _inboundPackets.emit(raw)
                            }
                        }

                        // Pacing calculation based on t_app_ms
                        val nextIndex = currentIndex + 1
                        if (nextIndex < preparedEntries.size) {
                            val currentTs = entry.t_app_ms
                            val nextTs = preparedEntries[nextIndex].t_app_ms
                            if (nextTs > currentTs) {
                                val delta = nextTs - currentTs
                                if (speedMultiplier > 0.0 && !speedMultiplier.isInfinite()) {
                                    val delayMs = (delta / speedMultiplier).toLong()
                                    if (delayMs > 0) {
                                        delay(delayMs)
                                    }
                                }
                            }
                        }

                        currentIndex++
                    }

                    if (loop && isActive) {
                        currentIndex = 0
                    }
                } while (loop && isActive)
            } catch (e: CancellationException) {
                // Normal cancellation
            } catch (e: Exception) {
                _linkEvents.value = LinkEvent.Error("Log replay error: ${e.message}", e)
            }
        }
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun fromJsonLines(
            jsonLines: String,
            speedMultiplier: Double = 1.0,
            loop: Boolean = false,
            faultConfig: FaultSimulationConfig = FaultSimulationConfig(),
            scope: CoroutineScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
        ): LogReplayClient {
            val entries = jsonLines.lineSequence()
                .filter { it.isNotBlank() }
                .map { json.decodeFromString<LogEntry>(it) }
                .toList()
            return LogReplayClient(entries, speedMultiplier, loop, faultConfig, scope)
        }
    }
}
