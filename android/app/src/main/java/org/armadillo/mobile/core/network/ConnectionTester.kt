package org.armadillo.mobile.core.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.NoRouteToHostException
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException

enum class ProbeStatus {
    OK,
    TIMEOUT,
    REFUSED,
    WRONG_WIFI,
    ERROR
}

data class ProbeOutcome(
    val status: ProbeStatus,
    val detail: String
)

data class ConnectionTestReport(
    val control: ProbeOutcome,
    val video: ProbeOutcome
)

class ConnectionTester(
    private val tcpProbe: (host: String, port: Int, timeoutMs: Int) -> Unit = ::defaultTcpProbe,
    private val httpProbe: (url: String, timeoutMs: Int) -> Int = ::defaultHttpProbe
) {
    suspend fun test(
        host: String,
        port: Int,
        videoUrl: String,
        timeoutMs: Int = 2500
    ): ConnectionTestReport = withContext(Dispatchers.IO) {
        val controlOutcome = try {
            tcpProbe(host, port, timeoutMs)
            ProbeOutcome(ProbeStatus.OK, "OK ($host:$port reachable)")
        } catch (t: Throwable) {
            classifyException(t)
        }

        val videoOutcome = try {
            val code = httpProbe(videoUrl, timeoutMs)
            if (code in 200..299) {
                ProbeOutcome(ProbeStatus.OK, "OK (HTTP $code)")
            } else {
                ProbeOutcome(ProbeStatus.ERROR, "HTTP status $code")
            }
        } catch (t: Throwable) {
            classifyException(t)
        }

        ConnectionTestReport(control = controlOutcome, video = videoOutcome)
    }

    companion object {
        internal fun classifyException(t: Throwable): ProbeOutcome {
            val msg = t.message.orEmpty()
            val lower = msg.lowercase()
            return when {
                t is SocketTimeoutException -> ProbeOutcome(
                    ProbeStatus.TIMEOUT,
                    "Timed out (firewall, power, or host offline)"
                )
                t is NoRouteToHostException || t is UnknownHostException -> ProbeOutcome(
                    ProbeStatus.WRONG_WIFI,
                    "Wrong Wi-Fi or host unreachable (${t.javaClass.simpleName})"
                )
                lower.contains("network is unreachable") ||
                    lower.contains("host is unreachable") ||
                    lower.contains("enetunreach") ||
                    lower.contains("ehostunreach") -> ProbeOutcome(
                    ProbeStatus.WRONG_WIFI,
                    "Wrong Wi-Fi or subnet unreachable ($msg)"
                )
                t is ConnectException && (lower.contains("refused") || lower.contains("econnrefused")) -> ProbeOutcome(
                    ProbeStatus.REFUSED,
                    "Connection refused (host reachable, service not running)"
                )
                t is ConnectException -> ProbeOutcome(
                    ProbeStatus.REFUSED,
                    "Connection refused${if (msg.isNotBlank()) ": $msg" else ""}"
                )
                else -> ProbeOutcome(
                    ProbeStatus.ERROR,
                    msg.ifBlank { t.javaClass.simpleName }
                )
            }
        }

        private fun defaultTcpProbe(host: String, port: Int, timeoutMs: Int) {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(host, port), timeoutMs)
            }
        }

        private fun defaultHttpProbe(url: String, timeoutMs: Int): Int {
            val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                requestMethod = "GET"
                instanceFollowRedirects = true
            }
            return try {
                connection.connect()
                connection.responseCode
            } finally {
                connection.disconnect()
            }
        }
    }
}
