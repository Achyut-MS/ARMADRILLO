package org.armadillo.mobile.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.armadillo.mobile.ui.theme.DarkBorder
import org.armadillo.mobile.ui.theme.DarkSurface
import org.armadillo.mobile.ui.theme.StatusAmber
import org.armadillo.mobile.ui.theme.TextMuted
import org.armadillo.mobile.ui.theme.TextPrimary

/** Runs the drill only while a finger stays on it. */
@Composable
fun DrillButton(
    isRunning: Boolean,
    onPress: () -> Unit,
    onRelease: () -> Unit,
    enabled: Boolean,
    notFitted: Boolean = false,
    modifier: Modifier = Modifier
) {
    val effectiveEnabled = enabled && !notFitted
    val currentOnPress by rememberUpdatedState(onPress)
    val currentOnRelease by rememberUpdatedState(onRelease)
    val shape = RoundedCornerShape(10.dp)

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(shape)
            .background(if (isRunning && effectiveEnabled) StatusAmber else DarkSurface)
            .border(BorderStroke(1.5.dp, if (effectiveEnabled) StatusAmber else DarkBorder), shape)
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
        val label = when {
            notFitted -> "DRILL NOT FITTED"
            isRunning -> "DRILLING..."
            else -> "HOLD TO DRILL"
        }
        val textColor = when {
            !effectiveEnabled -> TextMuted
            isRunning -> Color.Black
            else -> TextPrimary
        }
        ButtonLabel(label, textColor)
    }
}

@Composable
fun LedButton(isOn: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    Button(
        onClick = onToggle,
        colors = ButtonDefaults.buttonColors(
            containerColor = if (isOn) Color.White else DarkSurface,
            contentColor = if (isOn) Color.Black else TextPrimary
        ),
        border = BorderStroke(1.5.dp, DarkBorder),
        shape = RoundedCornerShape(10.dp),
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
            .testTag("btn_led")
    ) {
        ButtonLabel(if (isOn) "LED: ON" else "LED: OFF", if (isOn) Color.Black else TextPrimary)
    }
}

@Composable
private fun ButtonLabel(text: String, color: Color) {
    Text(
        text = text,
        color = color,
        fontWeight = FontWeight.Bold,
        fontFamily = FontFamily.Monospace,
        fontSize = 12.sp
    )
}
