package com.autocare.ai

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.viewmodel.compose.viewModel
import com.autocare.ai.ui.diagnose.DiagnoseScreen
import com.autocare.ai.ui.diagnose.DiagnoseViewModel
import com.autocare.ai.ui.theme.AutoCareTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AutoCareTheme {
                val diagnoseViewModel: DiagnoseViewModel = viewModel()
                val uiState by diagnoseViewModel.uiState.collectAsState()

                DiagnoseScreen(
                    uiState = uiState,
                    onCarModelChange = diagnoseViewModel::onCarModelChange,
                    onEngineTypeSelected = diagnoseViewModel::onEngineTypeSelected,
                    onMileageChange = diagnoseViewModel::onMileageChange,
                    onSymptomChange = diagnoseViewModel::onSymptomChange,
                    onApplyExample = diagnoseViewModel::applyExample,
                    onTestConnection = diagnoseViewModel::checkConnection,
                    onClearHealthCheck = diagnoseViewModel::clearHealthCheck,
                    onUpdateSettings = diagnoseViewModel::updateConnectionSettings,
                    onResetForm = diagnoseViewModel::resetForm,
                    onSubmit = diagnoseViewModel::submitDiagnosis,
                )
            }
        }
    }
}
