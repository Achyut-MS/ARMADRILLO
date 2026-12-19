package org.armadillo.mobile.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.FlashlightOff
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.armadillo.mobile.feature.console.ConsoleUiState
import org.armadillo.mobile.ui.theme.AccentCyan
import org.armadillo.mobile.ui.theme.AccentPurple
import org.armadillo.mobile.ui.theme.DarkBackground
import org.armadillo.mobile.ui.theme.DarkBorder
import org.armadillo.mobile.ui.theme.StatusAmber
import org.armadillo.mobile.ui.theme.TextMuted
import org.armadillo.mobile.ui.theme.TextPrimary
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Maps a joystick displacement vector relative to center into a cardinal [DriveDirection],
 * or null if within [deadzonePx].
 */
fun resolveJoystickDirection(dx: Float, dy: Float, deadzonePx: Float): DriveDirection? {
    if (hypot(dx, dy) < deadzonePx) return null
    return if (abs(dy) >= abs(dx)) {
        if (dy < 0f) DriveDirection.FORWARD else DriveDirection.REVERSE
    } else {
        if (dx < 0f) DriveDirection.LEFT else DriveDirection.RIGHT
    }
}

/**
 * Semi-transparent Genshin Impact-style virtual joystick for hold-to-drive control.
 * Sends press on entering/changing direction and release (STOP) whenever returning to center,
 * lifting a finger, or cancelling the gesture.
 */
@Composable
fun VirtualJoystick(
    onDirectionPress: (DriveDirection) -> Unit,
    onDirectionRelease: (DriveDirection) -> Unit,
    disabled: Boolean = false,
    modifier: Modifier = Modifier,
    size: Dp = 116.dp
) {
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val sizePx = with(density) { size.toPx() }
    val maxRadiusPx = with(density) { 36.dp.toPx() }
    val deadzonePx = with(density) { 12.dp.toPx() }
    val knobRadiusPx = with(density) { 21.dp.toPx() }

    val currentOnPress by rememberUpdatedState(onDirectionPress)
    val currentOnRelease by rememberUpdatedState(onDirectionRelease)

    var knobOffset by remember { mutableStateOf(Offset.Zero) }
    var activeDirection by remember { mutableStateOf<DriveDirection?>(null) }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .alpha(if (disabled) 0.45f else 1f)
            .testTag("drive_pad")
            .pointerInput(!disabled, sizePx) {
                if (disabled) return@pointerInput
                val center = Offset(sizePx / 2f, sizePx / 2f)

                fun updateFromPointer(pos: Offset) {
                    val raw = pos - center
                    val dist = hypot(raw.x, raw.y)
                    val clamped = if (dist > maxRadiusPx && dist > 0f) {
                        Offset(raw.x / dist * maxRadiusPx, raw.y / dist * maxRadiusPx)
                    } else {
                        raw
                    }
                    knobOffset = clamped

                    val nextDir = resolveJoystickDirection(clamped.x, clamped.y, deadzonePx)
                    if (nextDir != activeDirection) {
                        activeDirection?.let { currentOnRelease(it) }
                        if (nextDir != null) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            currentOnPress(nextDir)
                        }
                        activeDirection = nextDir
                    }
                }

                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    updateFromPointer(down.position)
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                change.consume()
                                break
                            }
                            change.consume()
                            updateFromPointer(change.position)
                        }
                    } finally {
                        val prev = activeDirection
                        activeDirection = null
                        knobOffset = Offset.Zero
                        if (prev != null) {
                            currentOnRelease(prev)
                        }
                    }
                }
            }
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .testTag("virtual_joystick")
        ) {
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val baseRadius = this.size.minDimension / 2f - 4f

            // Translucent circular base
            drawCircle(
                color = DarkBackground.copy(alpha = 0.45f),
                radius = baseRadius,
                center = center
            )
            drawCircle(
                color = if (activeDirection != null) AccentCyan.copy(alpha = 0.85f) else AccentCyan.copy(alpha = 0.45f),
                radius = baseRadius,
                center = center,
                style = Stroke(width = 2.5f)
            )

            // Inner deadzone guide ring
            drawCircle(
                color = Color.White.copy(alpha = 0.16f),
                radius = deadzonePx,
                center = center,
                style = Stroke(width = 1.5f)
            )

            // Cardinal directional ticks (F / B / L / R)
            val tickInner = baseRadius - 10f
            val tickOuter = baseRadius - 2f
            val dirs = listOf(
                DriveDirection.FORWARD to Offset(0f, -1f),
                DriveDirection.REVERSE to Offset(0f, 1f),
                DriveDirection.LEFT to Offset(-1f, 0f),
                DriveDirection.RIGHT to Offset(1f, 0f)
            )
            dirs.forEach { (dir, unit) ->
                val isDirActive = activeDirection == dir
                drawLine(
                    color = if (isDirActive) AccentCyan else Color.White.copy(alpha = 0.42f),
                    start = center + unit * tickInner,
                    end = center + unit * tickOuter,
                    strokeWidth = if (isDirActive) 5f else 2.5f
                )
            }

            // Draggable thumb knob
            val knobCenter = center + knobOffset
            drawCircle(
                color = if (activeDirection != null) AccentCyan.copy(alpha = 0.35f) else Color.White.copy(alpha = 0.22f),
                radius = knobRadiusPx,
                center = knobCenter
            )
            drawCircle(
                color = if (activeDirection != null) AccentCyan else Color.White.copy(alpha = 0.72f),
                radius = knobRadiusPx,
                center = knobCenter,
                style = Stroke(width = 2.5f)
            )
        }
    }
}

/**
 * Semi-transparent game-HUD action cluster floating on the lower-right of the camera feed.
 */
@Composable
fun HudActionCluster(
    uiState: ConsoleUiState,
    onLandmarkClick: () -> Unit,
    onLandmarkResetClick: () -> Unit,
    onDrillPress: () -> Unit,
    onDrillRelease: () -> Unit,
    onLedToggle: () -> Unit,
    onStopClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    val isPending = uiState.controls.landmark.isPending
    val isLedOn = uiState.controls.ledOn
    val isEstopLatched = uiState.controls.estop.isLatched

    val pulseTransition = rememberInfiniteTransition(label = "hud_lm_pulse")
    val lmAlpha by pulseTransition.animateFloat(
        initialValue = 0.55f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(600),
            repeatMode = RepeatMode.Reverse
        ),
        label = "hud_lm_alpha"
    )

    Column(
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.testTag("hud_action_cluster")
    ) {
        // Top row: Landmark, Reset LM, LED
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Reset Landmark
            HudCircleButton(
                size = 38.dp,
                bgColor = DarkBackground.copy(alpha = 0.52f),
                borderColor = Color.White.copy(alpha = 0.45f),
                enabled = true,
                tag = "btn_landmark_reset",
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLandmarkResetClick()
                }
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = "Reset Landmark Sequence",
                    tint = TextPrimary,
                    modifier = Modifier.size(18.dp)
                )
            }

            // Set Landmark
            HudCircleButton(
                size = 44.dp,
                bgColor = if (isPending) AccentPurple.copy(alpha = 0.4f) else AccentPurple.copy(alpha = 0.55f),
                borderColor = AccentPurple,
                enabled = !isPending,
                tag = "btn_landmark_set",
                modifier = Modifier.alpha(if (isPending) lmAlpha else 1f),
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLandmarkClick()
                }
            ) {
                Icon(
                    imageVector = Icons.Default.Bookmark,
                    contentDescription = "Set Landmark",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }

            // LED Toggle
            HudCircleButton(
                size = 44.dp,
                bgColor = if (isLedOn) Color.White.copy(alpha = 0.82f) else DarkBackground.copy(alpha = 0.52f),
                borderColor = if (isLedOn) Color.White else AccentCyan.copy(alpha = 0.7f),
                enabled = true,
                tag = "btn_led",
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLedToggle()
                }
            ) {
                Icon(
                    imageVector = if (isLedOn) Icons.Default.FlashlightOn else Icons.Default.FlashlightOff,
                    contentDescription = if (isLedOn) "LED On" else "LED Off",
                    tint = if (isLedOn) Color.Black else AccentCyan,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        // Bottom row: Hold-to-drill pill + STOP circular button
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            HudDrillButton(
                isRunning = uiState.controls.drillRunning,
                onPress = onDrillPress,
                onRelease = onDrillRelease,
                enabled = uiState.controls.isDrillEnabled,
                notFitted = uiState.controls.isDrillNotFittedOrSimulated
            )

            HudCircleButton(
                size = 48.dp,
                bgColor = if (isEstopLatched) DarkBackground.copy(alpha = 0.35f) else StatusAmber.copy(alpha = 0.28f),
                borderColor = if (isEstopLatched) DarkBorder else StatusAmber,
                enabled = !isEstopLatched,
                tag = "btn_drive_stop",
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onStopClick()
                }
            ) {
                Icon(
                    imageVector = Icons.Default.Stop,
                    contentDescription = "Stop",
                    tint = if (isEstopLatched) TextMuted else StatusAmber,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}

@Composable
private fun HudCircleButton(
    size: Dp,
    bgColor: Color,
    borderColor: Color,
    enabled: Boolean,
    tag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    Surface(
        color = bgColor,
        shape = CircleShape,
        border = BorderStroke(1.5.dp, borderColor),
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
            .testTag(tag)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            content()
        }
    }
}

@Composable
private fun HudDrillButton(
    isRunning: Boolean,
    onPress: () -> Unit,
    onRelease: () -> Unit,
    enabled: Boolean,
    notFitted: Boolean,
    modifier: Modifier = Modifier
) {
    val effectiveEnabled = enabled && !notFitted
    val currentOnPress by rememberUpdatedState(onPress)
    val currentOnRelease by rememberUpdatedState(onRelease)
    val shape = RoundedCornerShape(20.dp)

    val label = when {
        notFitted -> "DRILL NOT FITTED"
        isRunning -> "DRILLING..."
        else -> "DRILL"
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(40.dp)
            .clip(shape)
            .background(
                when {
                    !effectiveEnabled -> DarkBackground.copy(alpha = 0.50f)
                    isRunning -> StatusAmber.copy(alpha = 0.85f)
                    else -> DarkBackground.copy(alpha = 0.52f)
                }
            )
            .border(
                BorderStroke(1.5.dp, if (effectiveEnabled) StatusAmber else DarkBorder),
                shape
            )
            .padding(horizontal = 12.dp)
            .testTag("btn_drill")
            .pointerInput(effectiveEnabled) {
                awaitEachGesture {
                    awaitFirstDown()
                    if (!effectiveEnabled) return@awaitEachGesture
                    try {
                        currentOnPress()
                        waitForUpOrCancellation()
                    } finally {
                        currentOnRelease()
                    }
                }
            }
    ) {
        Text(
            text = label,
            maxLines = 1,
            color = when {
                !effectiveEnabled -> TextMuted
                isRunning -> Color.Black
                else -> TextPrimary
            },
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            fontSize = 10.sp
        )
    }
}
