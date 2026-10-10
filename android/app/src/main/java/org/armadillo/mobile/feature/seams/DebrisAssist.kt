package org.armadillo.mobile.feature.seams

interface DebrisAssist {
    val recommendation: String?
    val isActuateEnabled: Boolean
    val statusLabel: String
    suspend fun requestActuation(): Boolean
}

class PlaceholderDebrisAssist(
    override val recommendation: String? = "Clear obstruction detected ahead (Confidence: 84%)",
    override val isActuateEnabled: Boolean = false, // ALWAYS false until contract is defined
    override val statusLabel: String = "DEBRIS ASSIST (NOT WIRED - NO CONTRACT)"
) : DebrisAssist {
    override suspend fun requestActuation(): Boolean {
        // Safe: never auto-fire, never sends command
        return false
    }
}
