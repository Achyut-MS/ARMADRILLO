package org.armadillo.mobile.core.session

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.armadillo.mobile.feature.console.MotionStrategyType
import org.armadillo.mobile.feature.console.SettingsState
import org.armadillo.mobile.feature.console.TransportMode
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SettingsPreferencesTest {

    @Test
    fun testDefaultSettingsUsePiHotspot() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("armadillo_settings", Context.MODE_PRIVATE).edit().clear().commit()
        val prefs = SettingsPreferences(context)

        val defaults = prefs.loadSettings()
        assertEquals("10.42.0.1", defaults.tcpHost)
        assertEquals(8080, defaults.tcpPort)
        assertEquals("http://10.42.0.1:8081/stream", defaults.videoUrl)
    }

    @Test
    fun testSaveAndLoadSettingsInPreferences() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = SettingsPreferences(context)

        val settingsToSave = SettingsState(
            tcpHost = "192.168.1.150",
            tcpPort = 8888,
            videoUrl = "http://192.168.1.150:8081/stream",
            staleTimeoutMs = 3500L,
            repeatIntervalMs = 150L,
            activeMotionStrategyName = "TimedPulse",
            motionStrategy = MotionStrategyType.TIMED_PULSE,
            transportMode = TransportMode.STREAM_TCP,
            transportTypeName = "StreamTransportClient"
        )

        prefs.saveSettings(settingsToSave)

        val loaded = prefs.loadSettings()
        assertEquals("192.168.1.150", loaded.tcpHost)
        assertEquals(8888, loaded.tcpPort)
        assertEquals("http://192.168.1.150:8081/stream", loaded.videoUrl)
        assertEquals(3500L, loaded.staleTimeoutMs)
        assertEquals(150L, loaded.repeatIntervalMs)
        assertEquals("TimedPulse", loaded.activeMotionStrategyName)
        assertEquals(MotionStrategyType.TIMED_PULSE, loaded.motionStrategy)
        assertEquals(TransportMode.STREAM_TCP, loaded.transportMode)
        assertEquals("StreamTransportClient", loaded.transportTypeName)
    }
}
