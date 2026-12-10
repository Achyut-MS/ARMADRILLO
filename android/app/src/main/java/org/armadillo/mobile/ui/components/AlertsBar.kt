package org.armadillo.mobile.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.armadillo.mobile.core.connection.SystemAlert
import org.armadillo.mobile.ui.theme.DarkBorder
import org.armadillo.mobile.ui.theme.DarkCard
import org.armadillo.mobile.ui.theme.StatusAmber
import org.armadillo.mobile.ui.theme.StatusCyan
import org.armadillo.mobile.ui.theme.StatusRed
import org.armadillo.mobile.ui.theme.TextPrimary

@Composable
fun AlertsBar(
    alerts: List<SystemAlert>,
    modifier: Modifier = Modifier
) {
    if (alerts.isEmpty()) return

    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("alerts_bar")
    ) {
        alerts.take(2).forEach { alert ->
            val (icon, color) = when (alert) {
                is SystemAlert.ControlLost -> Icons.Default.ErrorOutline to StatusRed
                is SystemAlert.LinkLost -> Icons.Default.ErrorOutline to StatusRed
                is SystemAlert.HazardReceived -> Icons.Default.Warning to StatusAmber
                is SystemAlert.StalePosition -> Icons.Default.Warning to StatusAmber
                is SystemAlert.RisingCounters -> Icons.Default.Warning to StatusAmber
                is SystemAlert.SchemaVersionWarning -> Icons.Default.Info to StatusCyan
                is SystemAlert.SequenceReset -> Icons.Default.Info to StatusCyan
                is SystemAlert.LandmarkIgnored -> Icons.Default.Warning to StatusAmber
                is SystemAlert.EstopClearedLocally -> Icons.Default.Warning to StatusAmber
            }

            Surface(
                color = color.copy(alpha = 0.15f),
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, color.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = "Alert",
                        tint = color,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = alert.message,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            color = TextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    )
                }
            }
        }
    }
}
