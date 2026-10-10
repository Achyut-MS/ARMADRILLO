package org.armadillo.mobile.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.armadillo.mobile.core.connection.ConnectionState
import org.armadillo.mobile.ui.theme.DarkBorder
import org.armadillo.mobile.ui.theme.DarkCard
import org.armadillo.mobile.ui.theme.StatusAmber
import org.armadillo.mobile.ui.theme.StatusCyan
import org.armadillo.mobile.ui.theme.StatusGreen
import org.armadillo.mobile.ui.theme.StatusRed
import org.armadillo.mobile.ui.theme.TextMuted
import org.armadillo.mobile.ui.theme.TextPrimary
import org.armadillo.mobile.ui.theme.TextSecondary

@Composable
fun ConnectionBanner(
    connectionState: ConnectionState,
    fixAgeMs: Long?,
    transportName: String,
    modifier: Modifier = Modifier
) {
    val (statusColor, statusText) = when (connectionState) {
        ConnectionState.CONNECTED -> StatusGreen to "CONNECTED"
        ConnectionState.STALE -> StatusAmber to "STALE"
        ConnectionState.CONNECTING -> StatusCyan to "CONNECTING"
        ConnectionState.DISCONNECTED -> StatusRed to "DISCONNECTED"
        ConnectionState.REPLAY_FINISHED -> StatusCyan to "REPLAY FINISHED"
    }

    val animatedColor by animateColorAsState(targetValue = statusColor, label = "banner_status_color")

    Surface(
        color = DarkCard,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, DarkBorder),
        modifier = modifier
            .fillMaxWidth()
            .testTag("connection_banner")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            // Status Indicator Dot & Label
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(animatedColor)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = animatedColor,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace
                    ),
                    modifier = Modifier.testTag("connection_state_text")
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "($transportName)",
                    style = MaterialTheme.typography.bodyMedium.copy(
                        color = TextMuted,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                )
            }

            // Fix Age Display
            if (connectionState == ConnectionState.CONNECTED || connectionState == ConnectionState.STALE || connectionState == ConnectionState.REPLAY_FINISHED) {
                val ageText = when {
                    connectionState == ConnectionState.REPLAY_FINISHED -> "Complete"
                    fixAgeMs == null -> "Fix: --"
                    fixAgeMs < 1000 -> "Fix: ${fixAgeMs}ms"
                    else -> "Fix: ${"%.1f".format(fixAgeMs / 1000.0)}s"
                }
                Text(
                    text = ageText,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        color = if (connectionState == ConnectionState.STALE) StatusAmber else TextSecondary,
                        fontWeight = if (connectionState == ConnectionState.STALE) FontWeight.Bold else FontWeight.Normal,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    ),
                    modifier = Modifier.testTag("fix_age_text")
                )
            }
        }
    }
}
