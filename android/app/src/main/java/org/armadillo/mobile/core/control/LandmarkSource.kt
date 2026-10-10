package org.armadillo.mobile.core.control

interface LandmarkSource {
    fun getAvailableLandmarkIds(): List<String>
    fun validateLandmarkId(id: String): Boolean
}

class PreSurveyedLandmarkSource(
    private val preSurveyedIds: List<String> = listOf("LM-01", "LM-02", "LM-03", "MH-01", "MH-02")
) : LandmarkSource {
    override fun getAvailableLandmarkIds(): List<String> = preSurveyedIds
    override fun validateLandmarkId(id: String): Boolean = id.isNotBlank()
}

class ManualEntryLandmarkSource : LandmarkSource {
    override fun getAvailableLandmarkIds(): List<String> = emptyList()
    override fun validateLandmarkId(id: String): Boolean = id.trim().isNotEmpty()
}
