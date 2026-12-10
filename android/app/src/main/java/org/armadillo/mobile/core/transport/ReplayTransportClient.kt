package org.armadillo.mobile.core.transport

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import org.armadillo.mobile.core.model.CommandPacket
import kotlin.math.max

class ReplayTransportClient(
    packets: List<String>,
    var speedMultiplier: Double = 1.0,
    var loop: Boolean = false,
    var faultConfig: FaultSimulationConfig = FaultSimulationConfig(),
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
) : TransportClient {

    private val originalPackets = packets.toList()
    private var preparedPackets = mutableListOf<String>()
    private var preparedTimestamps = LongArray(0)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val _inboundPackets = MutableSharedFlow<String>(replay = 64, extraBufferCapacity = 1000)
    override val inboundPackets: Flow<String> = _inboundPackets.asSharedFlow()

    private val _linkEvents = MutableStateFlow<LinkEvent>(LinkEvent.Disconnected())
    override val linkEvents: Flow<LinkEvent> = _linkEvents.asStateFlow()

    private val _sentCommands = mutableListOf<CommandPacket>()
    val sentCommands: List<CommandPacket> get() = _sentCommands.toList()

    private var replayJob: Job? = null
    private var currentIndex = 0

    private val pauseMutex = Mutex()
    private var isPausedInternal = false
    private var pauseSignal: CompletableDeferred<Unit>? = null

    val isPaused: Boolean get() = isPausedInternal
    var isFinished: Boolean = false
        private set
    var onLoopRestart: (() -> Unit)? = null

    init {
        preparePacketList()
    }

    private fun preparePacketList() {
        val list = originalPackets.toMutableList()
        for ((idx1, idx2) in faultConfig.reorderedPairs) {
            if (idx1 in list.indices && idx2 in list.indices) {
                val tmp = list[idx1]
                list[idx1] = list[idx2]
                list[idx2] = tmp
            }
        }
        preparedPackets = list
        preparedTimestamps = LongArray(list.size) { i ->
            extractTimestampMsFast(list[i]) ?: -1L
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override suspend fun connect() {
        disconnectInternal(emitDisconnected = false)
        _inboundPackets.resetReplayCache()
        isFinished = false
        _linkEvents.value = LinkEvent.Connecting
        _linkEvents.value = LinkEvent.Connected
        startReplayLoop()
    }

    override suspend fun disconnect() {
        disconnectInternal(emitDisconnected = true)
    }

    private suspend fun disconnectInternal(emitDisconnected: Boolean) {
        replayJob?.cancelAndJoin()
        replayJob = null
        if (emitDisconnected) {
            _linkEvents.value = LinkEvent.Disconnected("Disconnected by user")
        }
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
        isFinished = false
        isPausedInternal = false
        pauseSignal?.complete(Unit)
        pauseSignal = null
        _inboundPackets.tryEmit("__SESSION_RESET__")
        onLoopRestart?.invoke()
        if (replayJob?.isActive != true) startReplayLoop()
    }

    private fun startReplayLoop() {
        replayJob = scope.launch {
            try {
                do {
                    while (currentIndex < preparedPackets.size && isActive) {
                        // Check pause
                        if (isPausedInternal) {
                            pauseSignal?.await()
                        }

                        val idx = currentIndex
                        val raw = preparedPackets[idx]

                        // Fault injection: Malformed injection
                        faultConfig.malformedInjections[idx]?.let { malformedStr ->
                            _inboundPackets.emit(malformedStr)
                        }

                        // Fault injection: Link drop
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

                        // Fault injection: Stall (stop sending while remaining connected)
                        if (faultConfig.stallAtIndex == idx) {
                            awaitCancellation()
                        }

                        // Fault injection: Drop packet
                        val isDropped = idx in faultConfig.dropIndices
                        if (!isDropped) {
                            _inboundPackets.emit(raw)

                            // Fault injection: Duplicate
                            if (idx in faultConfig.duplicateIndices) {
                                _inboundPackets.emit(raw)
                            }
                        }

                        // Pacing calculation using pre-computed timestamps
                        val nextIndex = currentIndex + 1
                        if (nextIndex < preparedPackets.size) {
                            val currentTs = preparedTimestamps[idx]
                            val nextTs = preparedTimestamps[nextIndex]
                            if (currentTs >= 0 && nextTs >= 0 && nextTs > currentTs) {
                                val delta = nextTs - currentTs
                                if (speedMultiplier > 0.0 && !speedMultiplier.isInfinite()) {
                                    val delayMs = (delta / speedMultiplier).toLong()
                                    if (delayMs > 0) {
                                        delay(delayMs)
                                    } else {
                                        yield()
                                    }
                                } else {
                                    yield()
                                }
                            } else {
                                yield()
                            }
                        } else {
                            yield()
                        }

                        currentIndex++
                    }

                    if (loop && isActive) {
                        currentIndex = 0
                        _inboundPackets.emit("__SESSION_RESET__")
                        onLoopRestart?.invoke()
                        yield()
                    }
                } while (loop && isActive)
                if (!loop && isActive) {
                    isFinished = true
                }
            } catch (e: CancellationException) {
                // Normal job cancellation
            } catch (e: Exception) {
                _linkEvents.value = LinkEvent.Error("Replay error: ${e.message}", e)
            }
        }
    }

    suspend fun injectInboundPacket(raw: String) {
        _inboundPackets.emit(raw)
    }

    private fun extractTimestampMsFast(raw: String): Long? {
        val key = "\"timestamp_ms\":"
        val idx = raw.indexOf(key)
        if (idx != -1) {
            val start = idx + key.length
            var end = start
            while (end < raw.length && (raw[end].isWhitespace() || raw[end] == ':')) {
                end++
            }
            val numStart = end
            while (end < raw.length && (raw[end].isDigit() || raw[end] == '-')) {
                end++
            }
            if (numStart < end) {
                return raw.substring(numStart, end).toLongOrNull()
            }
        }
        return try {
            val jsonElement = Json.parseToJsonElement(raw)
            jsonElement.jsonObject["timestamp_ms"]?.jsonPrimitive?.longOrNull
        } catch (e: Exception) {
            null
        }
    }

    companion object {
        fun fromGoldenSessionJson(
            jsonArrayString: String,
            speedMultiplier: Double = 1.0,
            loop: Boolean = false,
            faultConfig: FaultSimulationConfig = FaultSimulationConfig(),
            scope: CoroutineScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
        ): ReplayTransportClient {
            val element = Json.parseToJsonElement(jsonArrayString).jsonArray
            val packets = element.map { it.toString() }
            return ReplayTransportClient(packets, speedMultiplier, loop, faultConfig, scope)
        }
    }
}
