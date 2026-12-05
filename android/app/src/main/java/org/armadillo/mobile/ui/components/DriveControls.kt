package org.armadillo.mobile.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.armadillo.mobile.ui.theme.AccentCyan
import org.armadillo.mobile.ui.theme.AccentPurple
import org.armadillo.mobile.ui.theme.DarkBackground
import org.armadillo.mobile.ui.theme.DarkBorder
import org.armadillo.mobile.ui.theme.DarkCard
import org.armadillo.mobile.ui.theme.DarkSurface
import org.armadillo.mobile.ui.theme.EstopRed
import org.armadillo.mobile.ui.theme.StatusAmber
import org.armadillo.mobile.ui.theme.TextPrimary

enum class DriveDirection {
    FORWARD, REVERSE, LEFT, RIGHT
}

@Composable
fun EstopButton(
    isLatched: Boolean = false,
    isNotDelivered: Boolean = false,
    onTriggerEstop: () -> Unit = {},
    onClearConfirmed: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current

    val infiniteTransition = rememberInfiniteTransition(label = "estop_warning_pulse")
    val warningAlpha by infiniteTransition.animateFloat(
        initialValue = 0.6f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(400),
            repeatMode = RepeatMode.Reverse
        ),
        label = "warning_pulse_alpha"
    )

    Button(
        onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            if (isLatched) {
                onClearConfirmed()
            } else {
                onTriggerEstop()
            }
        },
        colors = ButtonDefaults.buttonColors(
            containerColor = when {
                isNotDelivered -> Color(0xFFD50000)
                isLatched -> Color(0xFFB71C1C)
                else -> EstopRed
            },
            contentColor = Color.White
        ),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            2.dp,
            if (isNotDelivered) StatusAmber else Color(0xFFFF8A80)
        ),
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 8.dp, pressedElevation = 2.dp),
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp)
            .alpha(if (isNotDelivered) warningAlpha else 1f)
            .testTag("btn_estop")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Default.PanTool,
                contentDescription = "Emergency Stop",
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = when {
                    isNotDelivered -> "ESTOP NOT DELIVERED (LINK DOWN)"
                    isLatched -> "ESTOP ENGAGED - CLICK TO CLEAR"
                    else -> "EMERGENCY STOP"
                },
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontWeight = FontWeight.Black,
                    letterSpacing = if (isNotDelivered) 0.5.sp else 1.5.sp,
                    fontSize = if (isNotDelivered) 14.sp else 18.sp,
                    color = Color.White
                )
            )
        }
    }
}

@Composable
fun DrivePad(
    onDirectionPress: (DriveDirection) -> Unit,
    onDirectionRelease: (DriveDirection) -> Unit,
    onStopClick: () -> Unit,
    disabled: Boolean = false,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current

    Surface(
        color = DarkCard,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, DarkBorder),
        modifier = modifier.testTag("drive_pad")
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(12.dp)
        ) {
            // Forward
            DriveButton(
                icon = Icons.Default.ArrowUpward,
                tag = "btn_drive_forward",
                onPress = { onDirectionPress(DriveDirection.FORWARD) },
                onRelease = { onDirectionRelease(DriveDirection.FORWARD) },
                enabled = !disabled
            )

            Row(
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(vertical = 4.dp)
            ) {
                // Left
                DriveButton(
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    tag = "btn_drive_left",
                    onPress = { onDirectionPress(DriveDirection.LEFT) },
                    onRelease = { onDirectionRelease(DriveDirection.LEFT) },
                    enabled = !disabled
                )

                Spacer(modifier = Modifier.width(8.dp))

                // Center Stop Button
                Button(
                    onClick = {
                        if (!disabled) {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onStopClick()
                        }
                    },
                    enabled = !disabled,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = DarkSurface,
                        contentColor = TextPrimary
                    ),
                    border = BorderStroke(1.5.dp, DarkBorder),
                    modifier = Modifier
                        .size(52.dp)
                        .testTag("btn_drive_stop")
                ) {
                    Icon(
                        imageVector = Icons.Default.Stop,
                        contentDescription = "Stop",
                        tint = StatusAmber,
                        modifier = Modifier.size(24.dp)
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                // Right
                DriveButton(
                    icon = Icons.AutoMirrored.Filled.ArrowForward,
                    tag = "btn_drive_right",
                    onPress = { onDirectionPress(DriveDirection.RIGHT) },
                    onRelease = { onDirectionRelease(DriveDirection.RIGHT) },
                    enabled = !disabled
                )
            }

            // Reverse
            DriveButton(
                icon = Icons.Default.ArrowDownward,
                tag = "btn_drive_reverse",
                onPress = { onDirectionPress(DriveDirection.REVERSE) },
                onRelease = { onDirectionRelease(DriveDirection.REVERSE) },
                enabled = !disabled
            )
        }
    }
}

@Composable
private fun DriveButton(
    icon: ImageVector,
    tag: String,
    onPress: () -> Unit,
    onRelease: () -> Unit,
    enabled: Boolean
) {
    val haptics = LocalHapticFeedback.current
    val currentOnPress by androidx.compose.runtime.rememberUpdatedState(onPress)
    val currentOnRelease by androidx.compose.runtime.rememberUpdatedState(onRelease)
    var isPressed by remember { mutableStateOf(false) }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(52.dp)
            .clip(CircleShape)
            .background(
                if (!enabled) DarkSurface.copy(alpha = 0.45f) else if (isPressed) AccentCyan.copy(alpha = 0.3f) else DarkSurface
            )
            .border(
                BorderStroke(1.5.dp, if (isPressed) AccentCyan else DarkBorder),
                CircleShape
            )
            .testTag(tag)
            .semantics {
                onClick {
                    if (!enabled) return@onClick true
                    currentOnPress()
                    currentOnRelease()
                    true
                }
            }
            .pointerInput(enabled) {
                awaitEachGesture {
                    awaitFirstDown()
                    if (!enabled) return@awaitEachGesture
                    isPressed = true
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    try {
                        currentOnPress()
                        waitForUpOrCancellation()
                    } finally {
                        isPressed = false
                        currentOnRelease()
                    }
                }
            }
    ) {
        Icon(
            imageVector = icon,
            contentDescription = tag,
            tint = if (isPressed) AccentCyan else TextPrimary,
            modifier = Modifier.size(24.dp)
        )
    }
}

@Composable
fun LandmarkButton(
    isPending: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val alpha by infiniteTransition.animateFloat(
        initialValue = 0.5f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(600),
            repeatMode = RepeatMode.Reverse
        ),
        label = "landmark_pending_alpha"
    )

    Button(
        onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            onClick()
        },
        enabled = !isPending,
        colors = ButtonDefaults.buttonColors(
            containerColor = if (isPending) AccentPurple.copy(alpha = 0.4f) else AccentPurple,
            contentColor = Color.White,
            disabledContainerColor = AccentPurple.copy(alpha = 0.3f),
            disabledContentColor = Color.White.copy(alpha = 0.7f)
        ),
        shape = RoundedCornerShape(10.dp),
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
            .alpha(if (isPending) alpha else 1f)
            .testTag("btn_landmark_set")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Default.Bookmark,
                contentDescription = "Set Landmark",
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = if (isPending) "LANDMARK PENDING..." else "SET LANDMARK",
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp
                )
            )
        }
    }
}

@Composable
fun LandmarkResetButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current

    Button(
        onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            onClick()
        },
        colors = ButtonDefaults.buttonColors(
            containerColor = DarkSurface,
            contentColor = TextPrimary
        ),
        border = BorderStroke(1.dp, DarkBorder),
        shape = RoundedCornerShape(8.dp),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
        modifier = modifier
            .fillMaxWidth()
            .height(36.dp)
            .testTag("btn_landmark_reset")
    ) {
        Icon(
            imageVector = Icons.Default.Refresh,
            contentDescription = "Reset Landmark Sequence",
            modifier = Modifier.size(15.dp)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = "RESET LM",
            maxLines = 1,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp
            )
        )
    }
}
