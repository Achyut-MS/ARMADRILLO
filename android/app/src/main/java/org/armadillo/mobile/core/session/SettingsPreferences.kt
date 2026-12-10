package org.armadillo.mobile.core.session

import android.content.Context
import android.content.SharedPreferences
import org.armadillo.mobile.feature.console.MotionStrategyType
import org.armadillo.mobile.feature.console.SettingsState
import org.armadillo.mobile.feature.console.TransportMode

class SettingsPreferences(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("armadillo_settings", Context.MODE_PRIVATE)

    fun loadSettings(): SettingsState {
        val host = prefs.getString(KEY_TCP_HOST, DEFAULT_HOST) ?: DEFAULT_HOST
        val port = prefs.getInt(KEY_TCP_PORT, DEFAULT_PORT)
        val defaultVideoUrl = "http://$host:8081/stream"
        val videoUrl = prefs.getString(KEY_VIDEO_URL, defaultVideoUrl) ?: defaultVideoUrl
        val staleTimeoutMs = prefs.getLong(KEY_STALE_TIMEOUT_MS, 1500L)
        val repeatIntervalMs = prefs.getLong(KEY_REPEAT_INTERVAL_MS, 100L)
        val motionStrategyName = prefs.getString(KEY_MOTION_STRATEGY, "RepeatedKeepAlive") ?: "RepeatedKeepAlive"
        val transportModeName = prefs.getString(KEY_TRANSPORT_MODE, "REPLAY") ?: "REPLAY"

        val motionStrategy = try {
            MotionStrategyType.valueOf(
                when (motionStrategyName) {
                    "RepeatedKeepAlive" -> "REPEATED_KEEP_ALIVE"
                    "TimedPulse" -> "TIMED_PULSE"
                    "LatchedUntilStop" -> "LATCHED_UNTIL_STOP"
                    else -> motionStrategyName
                }
            )
        } catch (e: Exception) {
            MotionStrategyType.REPEATED_KEEP_ALIVE
        }

        val transportMode = if (transportModeName == "STREAM_TCP") TransportMode.STREAM_TCP else TransportMode.REPLAY

        return SettingsState(
            tcpHost = host,
            tcpPort = port,
            videoUrl = videoUrl,
            staleTimeoutMs = staleTimeoutMs,
            repeatIntervalMs = repeatIntervalMs,
            activeMotionStrategyName = motionStrategyName,
            motionStrategy = motionStrategy,
            transportMode = transportMode,
            transportTypeName = if (transportMode == TransportMode.STREAM_TCP) "StreamTransportClient" else "ReplayTransportClient"
        )
    }

    fun saveSettings(settings: SettingsState) {
        prefs.edit()
            .putString(KEY_TCP_HOST, settings.tcpHost)
            .putInt(KEY_TCP_PORT, settings.tcpPort)
            .putString(KEY_VIDEO_URL, settings.videoUrl)
            .putLong(KEY_STALE_TIMEOUT_MS, settings.staleTimeoutMs)
            .putLong(KEY_REPEAT_INTERVAL_MS, settings.repeatIntervalMs)
            .putString(KEY_MOTION_STRATEGY, settings.activeMotionStrategyName)
            .putString(KEY_TRANSPORT_MODE, settings.transportMode.name)
            .apply()
    }

    companion object {
        const val DEFAULT_HOST = "10.42.0.1"
        const val DEFAULT_PORT = 8080
        const val DEFAULT_VIDEO_URL = "http://10.42.0.1:8081/stream"
        private const val KEY_TCP_HOST = "tcp_host"
        private const val KEY_TCP_PORT = "tcp_port"
        private const val KEY_VIDEO_URL = "video_url"
        private const val KEY_STALE_TIMEOUT_MS = "stale_timeout_ms"
        private const val KEY_REPEAT_INTERVAL_MS = "repeat_interval_ms"
        private const val KEY_MOTION_STRATEGY = "motion_strategy"
        private const val KEY_TRANSPORT_MODE = "transport_mode"
    }
}
