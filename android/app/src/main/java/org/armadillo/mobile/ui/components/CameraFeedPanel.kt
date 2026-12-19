package org.armadillo.mobile.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.armadillo.mobile.feature.seams.VideoSource
import org.armadillo.mobile.ui.theme.AccentCyan
import org.armadillo.mobile.ui.theme.DarkBackground
import org.armadillo.mobile.ui.theme.DarkBorder
import org.armadillo.mobile.ui.theme.DarkCard
import org.armadillo.mobile.ui.theme.DarkSurface
import org.armadillo.mobile.ui.theme.StatusAmber
import org.armadillo.mobile.ui.theme.StatusGreen
import org.armadillo.mobile.ui.theme.TextMuted
import org.armadillo.mobile.ui.theme.TextPrimary
import org.armadillo.mobile.ui.theme.TextSecondary

@Composable
fun CameraHudViewport(
    videoSource: VideoSource,
    modifier: Modifier = Modifier,
    overlay: @Composable BoxScope.() -> Unit = {}
) {
    val frame by videoSource.frameState.collectAsState()
    val streaming = frame.isAvailable && frame.bitmap != null

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(DarkBackground)
            .border(BorderStroke(1.dp, DarkBorder), RoundedCornerShape(12.dp))
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .testTag("camera_feed_viewport")
        ) {
        val bitmap = frame.bitmap
        if (streaming && bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = "Live Video Frame",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(16.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.VideocamOff,
                    contentDescription = "No Video",
                    tint = StatusAmber,
                    modifier = Modifier.size(36.dp)
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "NO VIDEO",
                    style = MaterialTheme.typography.titleMedium.copy(
                        color = StatusAmber,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp,
                        fontFamily = FontFamily.Monospace
                    )
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = frame.statusLabel,
                    style = MaterialTheme.typography.bodySmall.copy(
                        color = TextMuted,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace
                    )
                )
            }
        }

        // Compact translucent camera status pill (top-left)
        Surface(
            color = DarkBackground.copy(alpha = 0.55f),
            shape = RoundedCornerShape(6.dp),
            border = BorderStroke(
                1.dp,
                (if (streaming) StatusGreen else StatusAmber).copy(alpha = 0.7f)
            ),
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Icon(
                    imageVector = if (streaming) Icons.Default.Videocam else Icons.Default.VideocamOff,
                    contentDescription = "Camera Status",
                    tint = if (streaming) StatusGreen else StatusAmber,
                    modifier = Modifier.size(13.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = if (streaming) "LIVE CAMERA" else "NO VIDEO",
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = if (streaming) StatusGreen else StatusAmber,
                        fontWeight = FontWeight.Bold,
                        fontSize = 9.sp,
                        fontFamily = FontFamily.Monospace
                    )
                )
            }
        }

        overlay()
        }
    }
}

@Composable
fun CameraFeedPanel(
    videoSource: VideoSource,
    modifier: Modifier = Modifier
) {
    val frame by videoSource.frameState.collectAsState()

    Surface(
        color = DarkCard,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, DarkBorder),
        modifier = modifier
            .fillMaxWidth()
            .testTag("camera_feed_panel")
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (frame.isAvailable) Icons.Default.Videocam else Icons.Default.VideocamOff,
                        contentDescription = "Camera Icon",
                        tint = if (frame.isAvailable) StatusGreen else StatusAmber,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "LIVE CAMERA FEED (MJPEG)",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = TextSecondary,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    )
                }

                Surface(
                    color = if (frame.isAvailable) StatusGreen.copy(alpha = 0.15f) else StatusAmber.copy(alpha = 0.15f),
                    shape = RoundedCornerShape(4.dp),
                    border = BorderStroke(1.dp, if (frame.isAvailable) StatusGreen else StatusAmber)
                ) {
                    Text(
                        text = if (frame.isAvailable && frame.bitmap != null) "STREAMING" else "NO VIDEO",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = if (frame.isAvailable && frame.bitmap != null) StatusGreen else StatusAmber,
                            fontWeight = FontWeight.Bold,
                            fontSize = 9.sp,
                            fontFamily = FontFamily.Monospace
                        ),
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Video Viewport Area (16:9 Aspect Ratio)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(DarkBackground)
                    .border(BorderStroke(1.dp, DarkBorder), RoundedCornerShape(8.dp))
                    .testTag("camera_feed_viewport")
            ) {
                val bitmap = frame.bitmap
                if (frame.isAvailable && bitmap != null) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = "Live Video Frame",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    // Fallback / Placeholder "NO VIDEO" View
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(16.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.VideocamOff,
                            contentDescription = "No Video",
                            tint = StatusAmber,
                            modifier = Modifier.size(32.dp)
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "NO VIDEO",
                            style = MaterialTheme.typography.titleMedium.copy(
                                color = StatusAmber,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = frame.statusLabel,
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = TextMuted,
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Controls & Map operate independently",
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = TextSecondary,
                                fontSize = 9.sp
                            )
                        )
                    }
                }
            }
        }
    }
}
