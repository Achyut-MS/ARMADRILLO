package org.armadillo.mobile.feature.seams

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.io.ByteArrayInputStream

@OptIn(ExperimentalCoroutinesApi::class)
class MjpegVideoSourceTest {

    private val sampleJpegBytes = byteArrayOf(
        0xFF.toByte(), 0xD8.toByte(), // SOI
        0x01, 0x02, 0x03, 0x04,
        0xFF.toByte(), 0xD9.toByte()  // EOI
    )

    @Test
    fun testMjpegParserExtractsCompleteFrame() {
        val multipartPayload = ("--frame\r\n" +
                "Content-Type: image/jpeg\r\n" +
                "Content-Length: 8\r\n\r\n").toByteArray(Charsets.UTF_8) + sampleJpegBytes + "\r\n".toByteArray(Charsets.UTF_8)

        val inputStream = ByteArrayInputStream(multipartPayload)
        val extractedFrame = MjpegParser.readNextFrame(inputStream)

        assertNotNull(extractedFrame)
        assertArrayEquals(sampleJpegBytes, extractedFrame)
    }

    @Test
    fun testMjpegParserHandlesEmptyAndTruncatedStream() {
        val emptyStream = ByteArrayInputStream(byteArrayOf())
        assertNull(MjpegParser.readNextFrame(emptyStream))

        // Truncated (SOI without EOI)
        val truncatedStream = ByteArrayInputStream(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x10, 0x20))
        assertNull(MjpegParser.readNextFrame(truncatedStream))
    }

    @Test
    fun testMjpegVideoSourceInitialAndUnavailableState() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val scope = TestScope(testDispatcher)

        val videoSource = MjpegVideoSource(
            streamUri = "http://127.0.0.1:59999/non_existent_stream",
            scope = scope
        )

        assertFalse(videoSource.isAvailable)
        assertEquals("NO VIDEO", videoSource.statusLabel)

        videoSource.start()
        scope.advanceTimeBy(100)

        // On network failure, remains unavailable with informative error label
        assertFalse(videoSource.isAvailable)
        assertTrue(videoSource.statusLabel.contains("NO VIDEO"))

        videoSource.stop()
        assertFalse(videoSource.isAvailable)
    }

    @Test
    fun testPlaceholderVideoSourceAlwaysReportsAvailable() {
        val placeholder = PlaceholderVideoSource()
        assertTrue(placeholder.isAvailable)
        assertTrue(placeholder.statusLabel.contains("PLACEHOLDER"))
    }
}
