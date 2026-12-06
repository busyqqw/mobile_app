package com.autocare.ai.ui.diagnose

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.autocare.ai.BuildConfig
import com.autocare.ai.data.local.AutoCareDatabase
import com.autocare.ai.data.local.DiagnosisHistoryRecord
import com.autocare.ai.data.local.HistoryRepository
import com.autocare.ai.data.local.RoomHistoryRepository
import com.autocare.ai.data.remote.DiagnoseRepository
import com.autocare.ai.data.remote.DiagnoseRequestDto
import com.autocare.ai.data.remote.EngineOption
import com.autocare.ai.data.remote.NetworkDiagnoseRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class DiagnoseViewModel(
    private val repository: DiagnoseRepository = NetworkDiagnoseRepository(),
    private val historyRepository: HistoryRepository? = null,
) : ViewModel() {

    private val _uiState = MutableStateFlow(DiagnoseFormState())
    val uiState: StateFlow<DiagnoseFormState> = _uiState.asStateFlow()

    val historyRecords: StateFlow<List<DiagnosisHistoryRecord>> =
        (historyRepository?.observeHistory() ?: emptyFlow())
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = emptyList(),
            )

    fun onCarModelChange(value: String) {
        _uiState.update { it.copy(carModel = value.take(80)) }
    }

    fun onEngineTypeSelected(option: EngineOption) {
        _uiState.update { it.copy(engineType = option) }
    }

    fun onMileageChange(value: String) {
        val digitsOnly = value.filter { it.isDigit() }.take(7)
        _uiState.update { it.copy(mileageText = digitsOnly, mileageError = null) }
    }

    fun onSymptomChange(value: String) {
        _uiState.update { it.copy(symptom = value.take(600), symptomError = null) }
    }

    fun onObdCodeChange(value: String) {
        val cleaned = value.uppercase().filter { it.isLetterOrDigit() }.take(8)
        _uiState.update { it.copy(obdCode = cleaned, obdCodeError = null) }
    }

    fun onDrivingConditionChange(value: String) {
        _uiState.update { it.copy(drivingCondition = value.take(120)) }
    }

    fun applyExample(
        carModel: String,
        engine: EngineOption,
        mileage: String,
        symptom: String,
        obdCode: String = "",
        drivingCondition: String = "",
    ) {
        _uiState.update {
            it.copy(
                carModel = carModel,
                engineType = engine,
                mileageText = mileage,
                symptom = symptom,
                obdCode = obdCode,
                drivingCondition = drivingCondition,
                mileageError = null,
                symptomError = null,
                obdCodeError = null,
            )
        }
    }

    fun resetForm() {
        _uiState.update {
            if (it.isLoading) {
                it
            } else {
                it.copy(
                    carModel = "",
                    engineType = EngineOption.PETROL,
                    mileageText = "",
                    symptom = "",
                    obdCode = "",
                    drivingCondition = "",
                    mileageError = null,
                    symptomError = null,
                    obdCodeError = null,
                    screenState = DiagnoseScreenState.Idle,
                )
            }
        }
    }

    fun updateConnectionSettings(baseUrl: String, apiKey: String) {
        _uiState.update {
            it.copy(
                baseUrl = baseUrl.trim().ifEmpty { BuildConfig.DEFAULT_BASE_URL },
                customApiKey = apiKey.replace("\r", "").replace("\n", "").trim(),
                healthCheckState = HealthCheckState.Idle,
            )
        }
    }

    fun clearHealthCheck() {
        _uiState.update { it.copy(healthCheckState = HealthCheckState.Idle) }
    }

    fun checkConnection(baseUrl: String, apiKey: String) {
        if (_uiState.value.healthCheckState is HealthCheckState.Checking) return

        _uiState.update { it.copy(healthCheckState = HealthCheckState.Checking) }
        viewModelScope.launch {
            val result = repository.checkHealth(
                baseUrl = baseUrl,
                apiKey = apiKey,
            )
            _uiState.update { state ->
                result.fold(
                    onSuccess = { status ->
                        state.copy(healthCheckState = HealthCheckState.Connected(status))
                    },
                    onFailure = { error ->
                        val msg = error.message?.takeIf { it.isNotBlank() }
                            ?: "Не вдалося перевірити з'єднання із сервером."
                        state.copy(healthCheckState = HealthCheckState.Failed(msg))
                    },
                )
            }
        }
    }

    fun submitDiagnosis() {
        val current = _uiState.value
        if (current.isLoading) return

        val parsedMileage = current.mileageText.trim().toIntOrNull()
        val mileageErr = when {
            current.mileageText.isBlank() -> "Вкажіть поточний пробіг авто."
            parsedMileage == null || parsedMileage < 0 || parsedMileage > 2_000_000 ->
                "Пробіг має бути числом від 0 до 2 000 000 км."
            else -> null
        }

        val normalizedSymptom = current.symptom.trim()
        val symptomErr = when {
            normalizedSymptom.isEmpty() -> "Опишіть симптом або запитання щодо ТО."
            normalizedSymptom.length < 5 -> "Додайте трохи більше деталей (від 5 символів)."
            else -> null
        }

        val normalizedObd = current.obdCode.trim().uppercase()
        val obdRegex = Regex("^[PCBU][0-9A-F]{4}$")
        val obdErr = if (normalizedObd.isNotEmpty() && !obdRegex.matches(normalizedObd)) {
            "Формат коду OBD-II: P0420, C0035, B0100 або U0100."
        } else {
            null
        }

        if (mileageErr != null || symptomErr != null || obdErr != null) {
            _uiState.update {
                it.copy(
                    mileageError = mileageErr,
                    symptomError = symptomErr,
                    obdCodeError = obdErr,
                )
            }
            return
        }

        val normalizedCondition = current.drivingCondition.trim()
        val request = DiagnoseRequestDto(
            carModel = current.carModel.trim(),
            engineType = current.engineType.apiValue,
            mileageKm = parsedMileage!!,
            symptom = normalizedSymptom,
            obdCode = normalizedObd,
            drivingCondition = normalizedCondition,
        )

        _uiState.update { it.copy(screenState = DiagnoseScreenState.Loading) }

        viewModelScope.launch {
            val result = repository.analyze(
                baseUrl = current.baseUrl,
                apiKey = current.customApiKey,
                request = request,
            )

            result.onSuccess { data ->
                if (!data.isInsufficientData) {
                    val savedSymptom = if (normalizedObd.isNotEmpty()) {
                        "[$normalizedObd] $normalizedSymptom"
                    } else {
                        normalizedSymptom
                    }
                    try {
                        historyRepository?.saveDiagnosis(
                            carModel = current.carModel,
                            engineOption = current.engineType,
                            mileageKm = parsedMileage,
                            symptom = savedSymptom,
                            result = data,
                        )
                    } catch (_: Exception) {
                        // Збій локального запису не блокує відображення отриманого результату
                    }
                }
            }

            _uiState.update { state ->
                result.fold(
                    onSuccess = { data ->
                        val nextState = if (data.isInsufficientData) {
                            DiagnoseScreenState.InsufficientData(data)
                        } else {
                            DiagnoseScreenState.Success(data)
                        }
                        state.copy(screenState = nextState)
                    },
                    onFailure = { error ->
                        val safeMessage = error.message?.takeIf { it.isNotBlank() }
                            ?: "Не вдалося отримати відповідь. Спробуйте ще раз."
                        state.copy(screenState = DiagnoseScreenState.Error(safeMessage))
                    },
                )
            }
        }
    }

    fun deleteHistoryRecord(id: Long) {
        viewModelScope.launch {
            historyRepository?.deleteRecord(id)
        }
    }

    fun clearAllHistory() {
        viewModelScope.launch {
            historyRepository?.clearHistory()
        }
    }

    companion object {
        fun provideFactory(context: Context): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    val dao = AutoCareDatabase.getInstance(context).diagnosisHistoryDao()
                    return DiagnoseViewModel(
                        repository = NetworkDiagnoseRepository(),
                        historyRepository = RoomHistoryRepository(dao),
                    ) as T
                }
            }
    }
}
