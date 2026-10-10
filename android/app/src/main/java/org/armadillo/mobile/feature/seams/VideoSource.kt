package org.armadillo.mobile.feature.seams

interface VideoSource {
    val name: String
    val streamUri: String?
    val isAvailable: Boolean
    val statusLabel: String
}

class PlaceholderVideoSource(
    override val name: String = "Test Pattern (SMPTE Bars)",
    override val streamUri: String? = null,
    override val isAvailable: Boolean = true,
    override val statusLabel: String = "CAMERA FEED (PLACEHOLDER - NO CONTRACT)"
) : VideoSource
