package com.autocare.ai.data.local

import com.autocare.ai.data.remote.DiagnoseResult
import com.autocare.ai.data.remote.EngineOption
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

interface HistoryRepository {
    fun observeHistory(): Flow<List<DiagnosisHistoryRecord>>
    suspend fun saveDiagnosis(
        carModel: String,
        engineOption: EngineOption,
        mileageKm: Int,
        symptom: String,
        result: DiagnoseResult,
    ): Long
    suspend fun deleteRecord(id: Long)
    suspend fun clearHistory()
}

class RoomHistoryRepository(
    private val dao: DiagnosisHistoryDao,
) : HistoryRepository {

    override fun observeHistory(): Flow<List<DiagnosisHistoryRecord>> =
        dao.observeAll().map { entities ->
            entities.map(HistoryMapper::toDomain)
        }

    override suspend fun saveDiagnosis(
        carModel: String,
        engineOption: EngineOption,
        mileageKm: Int,
        symptom: String,
        result: DiagnoseResult,
    ): Long {
        val entity = HistoryMapper.toEntity(
            carModel = carModel,
            engineOption = engineOption,
            mileageKm = mileageKm,
            symptom = symptom,
            result = result,
        )
        return dao.insert(entity)
    }

    override suspend fun deleteRecord(id: Long) {
        dao.deleteById(id)
    }

    override suspend fun clearHistory() {
        dao.deleteAll()
    }
}
