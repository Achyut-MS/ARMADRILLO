package org.armadillo.mobile.core.network

import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class ConnectionTesterTest {

    @Test
    fun testSplitControlOkAndVideoRefused() = runBlocking {
        val tester = ConnectionTester(
            tcpProbe = { _, _, _ -> },
            httpProbe = { _, _ -> throw ConnectException("Connection refused") }
        )

        val report = tester.test("10.42.0.1", 8080, "http://10.42.0.1:8081/stream")
        assertEquals(ProbeStatus.OK, report.control.status)
        assertEquals(ProbeStatus.REFUSED, report.video.status)
        assertTrue(report.video.detail.contains("refused", ignoreCase = true))
    }

    @Test
    fun testTimeoutVsWrongWifiClassification() = runBlocking {
        val testerTimeout = ConnectionTester(
            tcpProbe = { _, _, _ -> throw SocketTimeoutException("connect timed out") },
            httpProbe = { _, _ -> throw NoRouteToHostException("No route to host") }
        )

        val report = testerTimeout.test("10.42.0.1", 8080, "http://10.42.0.1:8081/stream")
        assertEquals(ProbeStatus.TIMEOUT, report.control.status)
        assertEquals(ProbeStatus.WRONG_WIFI, report.video.status)

        val unknownHost = ConnectionTester(
            tcpProbe = { _, _, _ -> throw UnknownHostException("unknown") },
            httpProbe = { _, _ -> 200 }
        ).test("armadrillo.local", 8080, "http://10.42.0.1:8081/stream")
        assertEquals(ProbeStatus.WRONG_WIFI, unknownHost.control.status)
        assertEquals(ProbeStatus.OK, unknownHost.video.status)
    }
}
