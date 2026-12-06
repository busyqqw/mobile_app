package com.autocare.ai.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.autocare.ai.data.remote.DiagnoseResult
import com.autocare.ai.data.remote.EngineOption
import com.autocare.ai.data.remote.UrgencyLevel
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

@Entity(tableName = "diagnosis_history")
data class DiagnosisHistoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val createdAtMillis: Long,
    val carModel: String,
    val engineTypeApi: String,
    val engineTypeLabel: String,
    val mileageKm: Int,
    val symptom: String,
    val urgencyApi: String,
    val summary: String,
    val possibleCausesJson: String,
    val checklistJson: String,
    val disclaimer: String,
    val processingMs: Int,
    val status: String = STATUS_DONE,
) {
    companion object {
        const val STATUS_DONE = "готово"
    }
}

data class DiagnosisHistoryRecord(
    val id: Long,
    val createdAtMillis: Long,
    val carModel: String,
    val engineTypeLabel: String,
    val mileageKm: Int,
    val symptom: String,
    val result: DiagnoseResult,
    val status: String,
) {
    fun shortVehicleSummary(): String {
        val prefix = carModel.trim()
        return if (prefix.isNotEmpty()) {
            "$prefix • $engineTypeLabel • $mileageKm км"
        } else {
            "$engineTypeLabel • $mileageKm км"
        }
    }
}

object HistoryMapper {
    private val gson = Gson()
    private val stringListType = object : TypeToken<List<String>>() {}.type

    fun toEntity(
        carModel: String,
        engineOption: EngineOption,
        mileageKm: Int,
        symptom: String,
        result: DiagnoseResult,
        createdAtMillis: Long = System.currentTimeMillis(),
    ): DiagnosisHistoryEntity = DiagnosisHistoryEntity(
        createdAtMillis = createdAtMillis,
        carModel = carModel.trim(),
        engineTypeApi = engineOption.apiValue,
        engineTypeLabel = engineOption.labelUk,
        mileageKm = mileageKm,
        symptom = symptom.trim(),
        urgencyApi = result.urgency.name.lowercase(),
        summary = result.summary,
        possibleCausesJson = gson.toJson(result.possibleCauses),
        checklistJson = gson.toJson(result.checklist),
        disclaimer = result.disclaimer,
        processingMs = result.processingMs,
        status = DiagnosisHistoryEntity.STATUS_DONE,
    )

    fun toDomain(entity: DiagnosisHistoryEntity): DiagnosisHistoryRecord {
        val causes: List<String> = try {
            gson.fromJson<List<String>>(entity.possibleCausesJson, stringListType).orEmpty()
        } catch (_: Exception) {
            emptyList()
        }
        val checklist: List<String> = try {
            gson.fromJson<List<String>>(entity.checklistJson, stringListType).orEmpty()
        } catch (_: Exception) {
            emptyList()
        }
        val urgency = UrgencyLevel.fromApi(entity.urgencyApi) ?: UrgencyLevel.MEDIUM

        return DiagnosisHistoryRecord(
            id = entity.id,
            createdAtMillis = entity.createdAtMillis,
            carModel = entity.carModel,
            engineTypeLabel = entity.engineTypeLabel,
            mileageKm = entity.mileageKm,
            symptom = entity.symptom,
            result = DiagnoseResult(
                urgency = urgency,
                summary = entity.summary,
                possibleCauses = causes,
                checklist = checklist,
                disclaimer = entity.disclaimer,
                processingMs = entity.processingMs,
            ),
            status = entity.status,
        )
    }
}
