package org.armadillo.mobile.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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
import org.armadillo.mobile.core.model.HazardData
import org.armadillo.mobile.feature.telemetry.HazardListState
import org.armadillo.mobile.ui.theme.DarkBorder
import org.armadillo.mobile.ui.theme.DarkCard
import org.armadillo.mobile.ui.theme.DarkSurface
import org.armadillo.mobile.ui.theme.StatusAmber
import org.armadillo.mobile.ui.theme.StatusRed
import org.armadillo.mobile.ui.theme.TextMuted
import org.armadillo.mobile.ui.theme.TextPrimary
import org.armadillo.mobile.ui.theme.TextSecondary

@Composable
fun HazardListPanel(
    hazards: HazardListState,
    onHazardClick: (HazardData) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = DarkCard,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, DarkBorder),
        modifier = modifier
            .fillMaxWidth()
            .testTag("hazard_list_panel")
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = "HAZARD LOG (${hazards.hazards.size})",
                style = MaterialTheme.typography.labelSmall.copy(
                    color = TextSecondary,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp,
                    fontFamily = FontFamily.Monospace
                )
            )

            Spacer(modifier = Modifier.height(8.dp))

            if (hazards.hazards.isEmpty()) {
                Text(
                    text = "No hazards detected in current inspection run.",
                    style = MaterialTheme.typography.bodyMedium.copy(
                        color = TextMuted,
                        fontSize = 11.sp
                    ),
                    modifier = Modifier.padding(vertical = 4.dp)
                )
            } else {
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    hazards.hazards.forEachIndexed { index, hazard ->
                        val isHighConfidence = hazard.confidence >= 0.8
                        val hazardColor = if (isHighConfidence) StatusRed else StatusAmber

                        Surface(
                            color = DarkSurface,
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, DarkBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onHazardClick(hazard) }
                                .testTag("hazard_item_$index")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Default.Warning,
                                        contentDescription = "Hazard",
                                        tint = hazardColor,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Column {
                                        val isSim = hazard.simulated == true
                                        val simPrefix = if (isSim) "[SIMULATED] " else ""
                                        Text(
                                            text = "$simPrefix${hazard.hazardClass}",
                                            style = MaterialTheme.typography.bodyMedium.copy(
                                                color = if (isSim) StatusAmber else TextPrimary,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 11.sp,
                                                fontFamily = FontFamily.Monospace
                                            )
                                        )
                                        Text(
                                            text = "Pos: (${"%.2f".format(hazard.x_m)}m, ${"%.2f".format(hazard.y_m)}m)",
                                            style = MaterialTheme.typography.bodyMedium.copy(
                                                color = TextMuted,
                                                fontSize = 10.sp,
                                                fontFamily = FontFamily.Monospace
                                            )
                                        )
                                    }
                                }

                                Text(
                                    text = "${(hazard.confidence * 100).toInt()}%",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        color = hazardColor,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
