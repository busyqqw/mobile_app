package com.autocare.ai.ui.diagnose

import com.autocare.ai.BuildConfig
import com.autocare.ai.data.remote.DiagnoseResult
import com.autocare.ai.data.remote.EngineOption

sealed interface DiagnoseScreenState {
    data object Idle : DiagnoseScreenState
    data object Loading : DiagnoseScreenState
    data class Success(val result: DiagnoseResult) : DiagnoseScreenState
    data class Error(val message: String) : DiagnoseScreenState
}

data class DiagnoseFormState(
    val carModel: String = "",
    val engineType: EngineOption = EngineOption.PETROL,
    val mileageText: String = "",
    val symptom: String = "",
    val mileageError: String? = null,
    val symptomError: String? = null,
    val baseUrl: String = BuildConfig.DEFAULT_BASE_URL,
    val customApiKey: String = "",
    val screenState: DiagnoseScreenState = DiagnoseScreenState.Idle,
) {
    val isLoading: Boolean
        get() = screenState is DiagnoseScreenState.Loading

    val hasCustomApiKey: Boolean
        get() = customApiKey.trim().isNotEmpty()
}
