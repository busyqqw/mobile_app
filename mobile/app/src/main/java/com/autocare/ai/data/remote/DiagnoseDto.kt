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
    @SerializedName("obd_code")
    val obdCode: String = "",
    @SerializedName("driving_condition")
    val drivingCondition: String = "",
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
    @SerializedName("result_status")
    val resultStatus: String? = null,
    @SerializedName("clarifying_questions")
    val clarifyingQuestions: List<String>? = null,
)

data class HealthResponseDto(
    @SerializedName("status")
    val status: String?,
    @SerializedName("service")
    val service: String?,
    @SerializedName("version")
    val version: String?,
    @SerializedName("ai_configured")
    val aiConfigured: Boolean?,
    @SerializedName("key_source")
    val keySource: String?,
    @SerializedName("model")
    val model: String?,
)

data class HealthStatus(
    val aiConfigured: Boolean,
    val keySource: String,
    val model: String,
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
    val resultStatus: String = "ready",
    val clarifyingQuestions: List<String> = emptyList(),
) {
    val isInsufficientData: Boolean
        get() = resultStatus == "insufficient_data"
}

fun DiagnoseResponseDto.toDomainOrNull(): DiagnoseResult? {
    val status = when (resultStatus?.trim()?.lowercase()) {
        null, "", "ready" -> "ready"
        "insufficient_data" -> "insufficient_data"
        else -> return null
    }
    val parsedUrgency = UrgencyLevel.fromApi(urgency)
        ?: if (status == "insufficient_data") UrgencyLevel.LOW else return null
    val cleanSummary = summary?.trim().orEmpty()
    val cleanCauses = possibleCauses.orEmpty().map { it.trim() }.filter { it.isNotEmpty() }
    val cleanChecklist = checklist.orEmpty().map { it.trim() }.filter { it.isNotEmpty() }
    val cleanQuestions = clarifyingQuestions.orEmpty().map { it.trim() }.filter { it.isNotEmpty() }
    val cleanDisclaimer = disclaimer?.trim().orEmpty()

    if (cleanSummary.isEmpty()) return null
    if (status == "ready" && (cleanCauses.isEmpty() || cleanChecklist.isEmpty())) {
        return null
    }
    if (status == "insufficient_data" && cleanQuestions.isEmpty()) {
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
        resultStatus = status,
        clarifyingQuestions = cleanQuestions,
    )
}

fun HealthResponseDto.toDomainOrNull(): HealthStatus? {
    if (status != "ok") return null
    return HealthStatus(
        aiConfigured = aiConfigured == true,
        keySource = keySource?.trim().orEmpty().ifEmpty { "none" },
        model = model?.trim().orEmpty().ifEmpty { "gemini-4-hydrogen" },
    )
}
