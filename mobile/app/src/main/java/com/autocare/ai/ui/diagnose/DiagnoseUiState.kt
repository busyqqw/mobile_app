package com.autocare.ai.ui.diagnose

import com.autocare.ai.BuildConfig
import com.autocare.ai.data.remote.DiagnoseResult
import com.autocare.ai.data.remote.EngineOption
import com.autocare.ai.data.remote.HealthStatus

sealed interface DiagnoseScreenState {
    data object Idle : DiagnoseScreenState
    data object Loading : DiagnoseScreenState
    data class Success(val result: DiagnoseResult) : DiagnoseScreenState
    data class InsufficientData(val result: DiagnoseResult) : DiagnoseScreenState
    data class Error(val message: String) : DiagnoseScreenState
}

sealed interface HealthCheckState {
    data object Idle : HealthCheckState
    data object Checking : HealthCheckState
    data class Connected(val status: HealthStatus) : HealthCheckState
    data class Failed(val message: String) : HealthCheckState
}

data class DiagnoseFormState(
    val carModel: String = "",
    val engineType: EngineOption = EngineOption.PETROL,
    val mileageText: String = "",
    val symptom: String = "",
    val obdCode: String = "",
    val drivingCondition: String = "",
    val mileageError: String? = null,
    val symptomError: String? = null,
    val obdCodeError: String? = null,
    val baseUrl: String = BuildConfig.DEFAULT_BASE_URL,
    val customApiKey: String = "",
    val screenState: DiagnoseScreenState = DiagnoseScreenState.Idle,
    val healthCheckState: HealthCheckState = HealthCheckState.Idle,
) {
    val isLoading: Boolean
        get() = screenState is DiagnoseScreenState.Loading

    val hasCustomApiKey: Boolean
        get() = customApiKey.trim().isNotEmpty()

    val canResetForm: Boolean
        get() = !isLoading && (
            carModel.isNotEmpty() ||
                mileageText.isNotEmpty() ||
                symptom.isNotEmpty() ||
                obdCode.isNotEmpty() ||
                drivingCondition.isNotEmpty() ||
                screenState !is DiagnoseScreenState.Idle
            )
}
