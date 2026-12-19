package org.armadillo.mobile.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import org.armadillo.mobile.core.connection.ConnectionState
import org.armadillo.mobile.feature.console.ConnectionBannerState
import org.armadillo.mobile.feature.console.ConsoleLayoutMode
import org.armadillo.mobile.feature.console.ConsoleUiState
import org.armadillo.mobile.feature.map.MapGestureController
import org.armadillo.mobile.ui.screens.ConsoleScreen
import org.armadillo.mobile.ui.theme.ArmadilloTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ConsoleComposeUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun estopButton_isDisplayedAndClickable_inConnectedState() {
        var clicked = false
        val uiState = ConsoleUiState(
            connectionBanner = ConnectionBannerState(connectionState = ConnectionState.CONNECTED)
        )
        composeTestRule.setContent {
            ArmadilloTheme {
                ConsoleScreen(
                    uiState = uiState,
                    gestureController = MapGestureController(),
                    onDirectionPress = {},
                    onDirectionRelease = {},
                    onStopClick = {},
                    onEstopClick = { clicked = true },
                    onLandmarkClick = {},
                    onSessionSelected = {},
                    onSpeedChanged = {},
                    onPauseToggle = {},
                    onResetReplay = {},
                    onFaultToggle = { _, _, _, _ -> },
                    onSaveSettings = {},
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        composeTestRule.onNodeWithTag("btn_estop").assertExists()
        composeTestRule.onNodeWithTag("btn_estop").performClick()
        assertTrue(clicked, "ESTOP click should register in CONNECTED state")
    }

    @Test
    fun estopButton_isDisplayedAndClickable_inStaleState() {
        var clicked = false
        val uiState = ConsoleUiState(
            connectionBanner = ConnectionBannerState(connectionState = ConnectionState.STALE, isStale = true)
        )
        composeTestRule.setContent {
            ArmadilloTheme {
                ConsoleScreen(
                    uiState = uiState,
                    gestureController = MapGestureController(),
                    onDirectionPress = {},
                    onDirectionRelease = {},
                    onStopClick = {},
                    onEstopClick = { clicked = true },
                    onLandmarkClick = {},
                    onSessionSelected = {},
                    onSpeedChanged = {},
                    onPauseToggle = {},
                    onResetReplay = {},
                    onFaultToggle = { _, _, _, _ -> },
                    onSaveSettings = {},
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        composeTestRule.onNodeWithTag("btn_estop").assertExists()
        composeTestRule.onNodeWithTag("btn_estop").performClick()
        assertTrue(clicked, "ESTOP click should register in STALE state")
    }

    @Test
    fun estopButton_isDisplayedAndClickable_inDisconnectedState() {
        var clicked = false
        val uiState = ConsoleUiState(
            connectionBanner = ConnectionBannerState(connectionState = ConnectionState.DISCONNECTED)
        )
        composeTestRule.setContent {
            ArmadilloTheme {
                ConsoleScreen(
                    uiState = uiState,
                    gestureController = MapGestureController(),
                    onDirectionPress = {},
                    onDirectionRelease = {},
                    onStopClick = {},
                    onEstopClick = { clicked = true },
                    onLandmarkClick = {},
                    onSessionSelected = {},
                    onSpeedChanged = {},
                    onPauseToggle = {},
                    onResetReplay = {},
                    onFaultToggle = { _, _, _, _ -> },
                    onSaveSettings = {},
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        composeTestRule.onNodeWithTag("btn_estop").assertExists()
        composeTestRule.onNodeWithTag("btn_estop").performClick()
        assertTrue(clicked, "ESTOP click should register in DISCONNECTED state")
    }

    @Test
    fun consoleScreen_rendersAllEssentialControls() {
        val uiState = ConsoleUiState()
        composeTestRule.setContent {
            ArmadilloTheme {
                ConsoleScreen(
                    uiState = uiState,
                    gestureController = MapGestureController(),
                    onDirectionPress = {},
                    onDirectionRelease = {},
                    onStopClick = {},
                    onEstopClick = {},
                    onLandmarkClick = {},
                    onSessionSelected = {},
                    onSpeedChanged = {},
                    onPauseToggle = {},
                    onResetReplay = {},
                    onFaultToggle = { _, _, _, _ -> },
                    onSaveSettings = {},
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        composeTestRule.onNodeWithTag("connection_banner").assertExists()
        composeTestRule.onNodeWithTag("btn_estop").assertExists()
        composeTestRule.onNodeWithTag("drive_pad").assertExists()
        composeTestRule.onNodeWithTag("btn_landmark_set").assertExists()
        composeTestRule.onNodeWithTag("telemetry_panel").assertExists()
        composeTestRule.onNodeWithTag("hazard_list_panel").assertExists()
        composeTestRule.onNodeWithTag("packet_stats_panel").assertExists()
    }

    @Test
    fun mapNode_hasGuaranteedNonZeroHeight_inPortrait() {
        val uiState = ConsoleUiState()
        composeTestRule.setContent {
            ArmadilloTheme {
                ConsoleScreen(
                    uiState = uiState,
                    gestureController = MapGestureController(),
                    onDirectionPress = {},
                    onDirectionRelease = {},
                    onStopClick = {},
                    onEstopClick = {},
                    onLandmarkClick = {},
                    onSessionSelected = {},
                    onSpeedChanged = {},
                    onPauseToggle = {},
                    onResetReplay = {},
                    onFaultToggle = { _, _, _, _ -> },
                    onSaveSettings = {},
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        val mapNode = composeTestRule.onNodeWithTag("map_canvas_container")
        mapNode.assertExists()
        val height = mapNode.fetchSemanticsNode().size.height
        assertTrue(height > 0, "Map node must have height > 0 in portrait, but was $height")
        composeTestRule.onNodeWithTag("pinned_bottom_controls").assertExists()
    }

    @Test
    @Config(qualifiers = "land")
    fun mapNode_hasNonZeroHeight_inLandscape() {
        val uiState = ConsoleUiState()
        composeTestRule.setContent {
            ArmadilloTheme {
                ConsoleScreen(
                    uiState = uiState,
                    gestureController = MapGestureController(),
                    onDirectionPress = {},
                    onDirectionRelease = {},
                    onStopClick = {},
                    onEstopClick = {},
                    onLandmarkClick = {},
                    onSessionSelected = {},
                    onSpeedChanged = {},
                    onPauseToggle = {},
                    onResetReplay = {},
                    onFaultToggle = { _, _, _, _ -> },
                    onSaveSettings = {},
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        val mapNode = composeTestRule.onNodeWithTag("map_canvas_container")
        mapNode.assertExists()
        val height = mapNode.fetchSemanticsNode().size.height
        assertTrue(height > 0, "Map node must have height > 0 in landscape, but was $height")
        composeTestRule.onNodeWithTag("landscape_console_layout").assertExists()
    }

    @Test
    fun headingCompassHud_isDisplayed_whenRobotStateAvailable() {
        val robotMarker = org.armadillo.mobile.feature.map.RobotMarkerRender(
            screenPosition = org.armadillo.mobile.core.math.ScreenPoint(100f, 100f),
            headingDeg = 270f,
            polygonVertices = emptyList(),
            isStale = false,
            fillColor = org.armadillo.mobile.feature.map.MapColor.RobotVibrant,
            strokeColor = org.armadillo.mobile.feature.map.MapColor.Black,
            worldHeadingDeg = 90.0
        )
        val uiState = ConsoleUiState(
            map = org.armadillo.mobile.feature.map.MapRenderModel(
                robotMarker = robotMarker
            )
        )
        composeTestRule.setContent {
            ArmadilloTheme {
                ConsoleScreen(
                    uiState = uiState,
                    gestureController = MapGestureController(),
                    onDirectionPress = {},
                    onDirectionRelease = {},
                    onStopClick = {},
                    onEstopClick = {},
                    onLandmarkClick = {},
                    onSessionSelected = {},
                    onSpeedChanged = {},
                    onPauseToggle = {},
                    onResetReplay = {},
                    onFaultToggle = { _, _, _, _ -> },
                    onSaveSettings = {},
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        composeTestRule.onNodeWithTag("map_heading_compass_hud").assertExists()
        composeTestRule.onNodeWithTag("compass_dial").assertExists()
        composeTestRule.onNodeWithTag("compass_heading_text").assertExists()
        composeTestRule.onNodeWithTag("compass_sector_text").assertExists()
    }

    @Test
    @Config(qualifiers = "w411dp-h915dp")
    fun auxAndResetButtons_renderAndTriggerCallbacks() {
        var resetClicked = false
        var ledClicked = false
        val uiState = ConsoleUiState()
        composeTestRule.setContent {
            ArmadilloTheme {
                ConsoleScreen(
                    uiState = uiState,
                    gestureController = MapGestureController(),
                    onDirectionPress = {},
                    onDirectionRelease = {},
                    onStopClick = {},
                    onEstopClick = {},
                    onLandmarkClick = {},
                    onLandmarkResetClick = { resetClicked = true },
                    onLedToggle = { ledClicked = true },
                    onSessionSelected = {},
                    onSpeedChanged = {},
                    onPauseToggle = {},
                    onResetReplay = {},
                    onFaultToggle = { _, _, _, _ -> },
                    onSaveSettings = {},
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        composeTestRule.onNodeWithTag("btn_landmark_reset").performClick()
        composeTestRule.onNodeWithTag("btn_drill").assertExists()
        composeTestRule.onNodeWithTag("btn_led").performClick()

        assertTrue(resetClicked, "Reset landmark button click should register")
        assertTrue(ledClicked, "LED toggle click should register")
    }

    @Test
    @Config(qualifiers = "land")
    fun cameraHudAndVirtualJoystick_renderInLandscape_andDrillShowsNotFitted() {
        val uiState = ConsoleUiState(
            controls = org.armadillo.mobile.feature.controls.ControlsPanelState(drillFitted = false)
        )
        composeTestRule.setContent {
            ArmadilloTheme {
                ConsoleScreen(
                    uiState = uiState,
                    gestureController = MapGestureController(),
                    onDirectionPress = {},
                    onDirectionRelease = {},
                    onStopClick = {},
                    onEstopClick = {},
                    onLandmarkClick = {},
                    onSessionSelected = {},
                    onSpeedChanged = {},
                    onPauseToggle = {},
                    onResetReplay = {},
                    onFaultToggle = { _, _, _, _ -> },
                    onSaveSettings = {},
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        composeTestRule.onNodeWithTag("camera_feed_viewport").assertExists()
        composeTestRule.onNodeWithTag("virtual_joystick").assertExists()
        composeTestRule.onNodeWithTag("hud_action_cluster").assertExists()
        composeTestRule.onNodeWithTag("btn_estop").assertExists()
        composeTestRule.onNodeWithTag("map_canvas_container").assertExists()
        composeTestRule.onNodeWithTag("btn_drill").assertExists()
        composeTestRule.onNodeWithTag("mpu_telemetry_panel").assertExists()
    }
}
