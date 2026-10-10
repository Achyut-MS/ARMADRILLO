package org.armadillo.mobile.feature.seams

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

data class VideoFrame(
    val frameBytes: ByteArray? = null,
    val bitmap: Bitmap? = null,
    val timestampMs: Long = 0L,
    val isAvailable: Boolean = false,
    val statusLabel: String = "NO VIDEO"
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false
        other as VideoFrame
        if (frameBytes != null) {
            if (other.frameBytes == null) return false
            if (!frameBytes.contentEquals(other.frameBytes)) return false
        } else if (other.frameBytes != null) return false
        if (timestampMs != other.timestampMs) return false
        if (isAvailable != other.isAvailable) return false
        if (statusLabel != other.statusLabel) return false
        return true
    }

    override fun hashCode(): Int {
        var result = frameBytes?.contentHashCode() ?: 0
        result = 31 * result + timestampMs.hashCode()
        result = 31 * result + isAvailable.hashCode()
        result = 31 * result + statusLabel.hashCode()
        return result
    }
}

interface VideoSource {
    val name: String
    val streamUri: String?
    val isAvailable: Boolean get() = frameState.value.isAvailable
    val statusLabel: String get() = frameState.value.statusLabel
    val frameState: StateFlow<VideoFrame>
    fun start()
    fun stop()
}

class PlaceholderVideoSource(
    override val name: String = "Test Pattern (SMPTE Bars)",
    override val streamUri: String? = null,
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
) : VideoSource {
    private val _frameState = MutableStateFlow(
        VideoFrame(
            frameBytes = null,
            bitmap = null,
            timestampMs = System.currentTimeMillis(),
            isAvailable = true,
            statusLabel = "CAMERA FEED (PLACEHOLDER)"
        )
    )
    override val frameState: StateFlow<VideoFrame> = _frameState.asStateFlow()

    override fun start() {}
    override fun stop() {}
}

object MjpegParser {
    private val SOI = byteArrayOf(0xFF.toByte(), 0xD8.toByte())
    private val EOI = byteArrayOf(0xFF.toByte(), 0xD9.toByte())

    /**
     * Reads a single JPEG frame from a multipart/x-mixed-replace InputStream.
     * Searches for SOI (0xFF, 0xD8) to EOI (0xFF, 0xD9).
     */
    fun readNextFrame(stream: InputStream): ByteArray? {
        val buffer = ByteArrayOutputStream()
        var prevByte = -1
        var inFrame = false

        while (true) {
            val b = stream.read()
            if (b == -1) return null

            if (!inFrame) {
                if (prevByte == 0xFF && b == 0xD8) {
                    inFrame = true
                    buffer.write(0xFF)
                    buffer.write(0xD8)
                }
            } else {
                buffer.write(b)
                if (prevByte == 0xFF && b == 0xD9) {
                    // Complete frame found
                    return buffer.toByteArray()
                }
            }
            prevByte = b
        }
    }
}

class MjpegVideoSource(
    override val name: String = "Live MJPEG Stream",
    override var streamUri: String? = "http://10.0.2.2:8081/stream",
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
) : VideoSource {

    private val _frameState = MutableStateFlow(
        VideoFrame(
            isAvailable = false,
            statusLabel = "NO VIDEO"
        )
    )
    override val frameState: StateFlow<VideoFrame> = _frameState.asStateFlow()

    private var streamJob: Job? = null
    private var isRunning = false

    override fun start() {
        if (isRunning) return
        isRunning = true
        streamJob = scope.launch(Dispatchers.IO) {
            while (isActive && isRunning) {
                val uri = streamUri
                if (uri.isNullOrBlank()) {
                    _frameState.value = VideoFrame(isAvailable = false, statusLabel = "NO VIDEO (No URI configured)")
                    delay(1000L)
                    continue
                }

                var connection: HttpURLConnection? = null
                try {
                    val url = URL(uri)
                    connection = (url.openConnection() as HttpURLConnection).apply {
                        connectTimeout = 3000
                        readTimeout = 5000
                        requestMethod = "GET"
                        setRequestProperty("Connection", "close")
                    }

                    val inputStream = BufferedInputStream(connection.inputStream)
                    _frameState.value = VideoFrame(
                        isAvailable = true,
                        statusLabel = "STREAM CONNECTED ($uri)"
                    )

                    while (isActive && isRunning) {
                        val frameBytes = MjpegParser.readNextFrame(inputStream)
                        if (frameBytes == null) break

                        val bitmap = try {
                            BitmapFactory.decodeByteArray(frameBytes, 0, frameBytes.size)
                        } catch (_: Throwable) {
                            null
                        }

                        _frameState.value = VideoFrame(
                            frameBytes = frameBytes,
                            bitmap = bitmap,
                            timestampMs = System.currentTimeMillis(),
                            isAvailable = true,
                            statusLabel = "LIVE MJPEG (${frameBytes.size} bytes)"
                        )
                    }
                } catch (e: CancellationException) {
                    break
                } catch (e: Exception) {
                    _frameState.value = VideoFrame(
                        isAvailable = false,
                        statusLabel = "NO VIDEO: Connection failed (${e.message ?: "Unknown error"})"
                    )
                } finally {
                    try {
                        connection?.disconnect()
                    } catch (_: Exception) {}
                }

                // Backoff before reconnecting
                delay(1500L)
            }
        }
    }

    override fun stop() {
        isRunning = false
        streamJob?.cancel()
        streamJob = null
        _frameState.value = VideoFrame(isAvailable = false, statusLabel = "NO VIDEO")
    }
}
