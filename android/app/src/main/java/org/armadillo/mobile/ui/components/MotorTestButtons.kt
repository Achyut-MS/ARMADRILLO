package org.armadillo.mobile.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.armadillo.mobile.ui.theme.AccentCyan
import org.armadillo.mobile.ui.theme.DarkBackground
import org.armadillo.mobile.ui.theme.StatusGreen

/** Tap to start one motor, tap again to stop it. 1 = left front, 2 = left rear. */
@Composable
fun MotorTestButtons(
    motorsOn: Set<Int>,
    enabled: Boolean,
    onToggle: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = modifier) {
        for (motor in 1..2) {
            val isOn = motor in motorsOn
            Surface(
                onClick = { onToggle(motor) },
                enabled = enabled,
                shape = RoundedCornerShape(8.dp),
                color = if (isOn) StatusGreen.copy(alpha = 0.85f) else DarkBackground.copy(alpha = 0.6f),
                border = BorderStroke(1.dp, if (isOn) StatusGreen else AccentCyan.copy(alpha = 0.7f)),
                modifier = Modifier
                    .testTag("btn_motor$motor")
                    .alpha(if (enabled) 1f else 0.45f)
            ) {
                Box(modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)) {
                    Text(
                        text = "MOTOR $motor" + if (isOn) " ON" else "",
                        color = if (isOn) Color.Black else AccentCyan,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        }
    }
}
