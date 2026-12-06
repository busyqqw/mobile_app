package com.autocare.ai.data.remote

import com.google.gson.annotations.SerializedName

data class DiagnoseRequestDto(
    @SerializedName("car_model")
    val carModel: String,
    @SerializedName("engine_type")
    val engineType: String,
    @SerializedName("mileage_km")
    val mileageKm: Int,
    @SerializedName("symptom")
    val symptom: String,
)

data class DiagnoseResponseDto(
    @SerializedName("urgency")
    val urgency: String?,
    @SerializedName("summary")
    val summary: String?,
    @SerializedName("possible_causes")
    val possibleCauses: List<String>?,
    @SerializedName("checklist")
    val checklist: List<String>?,
    @SerializedName("disclaimer")
    val disclaimer: String?,
    @SerializedName("processing_ms")
    val processingMs: Int?,
)

data class ErrorResponseDto(
    @SerializedName("error_code")
    val errorCode: String?,
    @SerializedName("message")
    val message: String?,
)

enum class EngineOption(val apiValue: String, val labelUk: String) {
    PETROL("petrol", "Бензин"),
    DIESEL("diesel", "Дизель"),
    HYBRID("hybrid", "Гібрид"),
    ELECTRIC("electric", "Електро"),
}

enum class UrgencyLevel(val labelUk: String) {
    LOW("Низька терміновість"),
    MEDIUM("Бажано на СТО"),
    HIGH("Термінова перевірка"),
    ;

    companion object {
        fun fromApi(raw: String?): UrgencyLevel? = when (raw?.lowercase()) {
            "low" -> LOW
            "medium" -> MEDIUM
            "high" -> HIGH
            else -> null
        }
    }
}

data class DiagnoseResult(
    val urgency: UrgencyLevel,
    val summary: String,
    val possibleCauses: List<String>,
    val checklist: List<String>,
    val disclaimer: String,
    val processingMs: Int,
)

fun DiagnoseResponseDto.toDomainOrNull(): DiagnoseResult? {
    val parsedUrgency = UrgencyLevel.fromApi(urgency) ?: return null
    val cleanSummary = summary?.trim().orEmpty()
    val cleanCauses = possibleCauses.orEmpty().map { it.trim() }.filter { it.isNotEmpty() }
    val cleanChecklist = checklist.orEmpty().map { it.trim() }.filter { it.isNotEmpty() }
    val cleanDisclaimer = disclaimer?.trim().orEmpty()

    if (cleanSummary.isEmpty() || cleanCauses.isEmpty() || cleanChecklist.isEmpty()) {
        return null
    }

    return DiagnoseResult(
        urgency = parsedUrgency,
        summary = cleanSummary,
        possibleCauses = cleanCauses,
        checklist = cleanChecklist,
        disclaimer = cleanDisclaimer.ifEmpty {
            "Попередня оцінка не замінює професійну діагностику на СТО."
        },
        processingMs = (processingMs ?: 0).coerceAtLeast(0),
    )
}
