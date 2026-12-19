package org.armadillo.mobile.core.transport

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.armadillo.mobile.core.model.CommandPacket
import org.armadillo.mobile.core.model.ContractPacket
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.Socket

class StreamTransportClient(
    val host: String = "127.0.0.1",
    val port: Int = 8080,
    val connectionTimeoutMs: Int = 3000,
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
) : TransportClient {

    @OptIn(ExperimentalCoroutinesApi::class)
    private val _inboundPackets = MutableSharedFlow<String>(replay = 64, extraBufferCapacity = 1000)
    override val inboundPackets: Flow<String> = _inboundPackets.asSharedFlow()

    private val _linkEvents = MutableStateFlow<LinkEvent>(LinkEvent.Disconnected())
    override val linkEvents: Flow<LinkEvent> = _linkEvents.asStateFlow()

    private var socket: Socket? = null
    private var writer: BufferedWriter? = null
    private var reader: BufferedReader? = null
    private var readJob: Job? = null
    private val sendMutex = Mutex()

    private val json = Json { 
        ignoreUnknownKeys = true 
        encodeDefaults = true 
        classDiscriminator = "type"
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override suspend fun connect() = withContext(Dispatchers.IO) {
        disconnectInternal(emitDisconnected = false)
        _inboundPackets.resetReplayCache()

        _linkEvents.value = LinkEvent.Connecting
        try {
            val sock = Socket()
            sock.connect(InetSocketAddress(host, port), connectionTimeoutMs)
            sock.tcpNoDelay = true

            val outWriter = BufferedWriter(OutputStreamWriter(sock.getOutputStream(), Charsets.UTF_8))
            val inReader = BufferedReader(InputStreamReader(sock.getInputStream(), Charsets.UTF_8))

            socket = sock
            writer = outWriter
            reader = inReader

            _linkEvents.value = LinkEvent.Connected
            startReadLoop(sock, inReader)
        } catch (e: Exception) {
            _linkEvents.value = LinkEvent.Error("Connection failed to $host:$port - ${e.message}", e)
        }
    }

    private fun startReadLoop(sock: Socket, inReader: BufferedReader) {
        readJob = scope.launch(Dispatchers.IO) {
            try {
                while (isActive && !sock.isClosed) {
                    val line = inReader.readLine() ?: break
                    val trimmed = line.trim()
                    if (trimmed.isNotEmpty()) {
                        _inboundPackets.emit(trimmed)
                    }
                }
                if (isActive) {
                    _linkEvents.value = LinkEvent.Disconnected("Remote endpoint closed stream")
                }
            } catch (e: CancellationException) {
                // Clean cancellation
            } catch (e: Exception) {
                if (isActive) {
                    _linkEvents.value = LinkEvent.Error("Stream read error: ${e.message}", e)
                }
            } finally {
                closeInternal()
            }
        }
    }

    override suspend fun send(commandPacket: CommandPacket): Boolean = withContext(Dispatchers.IO) {
        sendMutex.withLock {
            val w = writer ?: return@withContext false
            return@withContext try {
                val raw = json.encodeToString(ContractPacket.serializer(), commandPacket) + "\n"
                w.write(raw)
                w.flush()
                true
            } catch (e: Exception) {
                _linkEvents.value = LinkEvent.Error("Stream write error: ${e.message}", e)
                false
            }
        }
    }

    override suspend fun disconnect() = disconnectInternal(emitDisconnected = true)

    private suspend fun disconnectInternal(emitDisconnected: Boolean) = withContext(Dispatchers.IO) {
        closeInternal()
        readJob?.cancelAndJoin()
        readJob = null
        if (emitDisconnected) {
            _linkEvents.value = LinkEvent.Disconnected("Disconnected by operator")
        }
    }

    private fun closeInternal() {
        try {
            writer?.close()
        } catch (e: Exception) {}
        try {
            reader?.close()
        } catch (e: Exception) {}
        try {
            socket?.close()
        } catch (e: Exception) {}
        writer = null
        reader = null
        socket = null
    }
}
