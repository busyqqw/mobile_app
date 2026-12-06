package com.autocare.ai

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import com.autocare.ai.ui.diagnose.DiagnoseScreen
import com.autocare.ai.ui.diagnose.DiagnoseViewModel
import com.autocare.ai.ui.history.HistoryDetailScreen
import com.autocare.ai.ui.history.HistoryScreen
import com.autocare.ai.ui.theme.AutoCareTheme

private enum class AppTab {
    DIAGNOSE,
    HISTORY,
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AutoCareTheme {
                val diagnoseViewModel: DiagnoseViewModel = viewModel(
                    factory = DiagnoseViewModel.provideFactory(applicationContext),
                )
                val uiState by diagnoseViewModel.uiState.collectAsState()
                val historyRecords by diagnoseViewModel.historyRecords.collectAsState()

                var currentTab by remember { mutableStateOf(AppTab.DIAGNOSE) }
                var selectedHistoryId by remember { mutableStateOf<Long?>(null) }

                val selectedRecord = remember(historyRecords, selectedHistoryId) {
                    selectedHistoryId?.let { id -> historyRecords.find { it.id == id } }
                }

                if (selectedRecord != null) {
                    BackHandler { selectedHistoryId = null }
                    HistoryDetailScreen(
                        record = selectedRecord,
                        onBack = { selectedHistoryId = null },
                        onDelete = {
                            val idToDelete = selectedRecord.id
                            selectedHistoryId = null
                            diagnoseViewModel.deleteHistoryRecord(idToDelete)
                        },
                    )
                } else {
                    val bottomNav: @Composable () -> Unit = {
                        AutoCareBottomBar(
                            currentTab = currentTab,
                            historyCount = historyRecords.size,
                            onSelectTab = { currentTab = it },
                        )
                    }

                    when (currentTab) {
                        AppTab.DIAGNOSE -> DiagnoseScreen(
                            uiState = uiState,
                            onCarModelChange = diagnoseViewModel::onCarModelChange,
                            onEngineTypeSelected = diagnoseViewModel::onEngineTypeSelected,
                            onMileageChange = diagnoseViewModel::onMileageChange,
                            onSymptomChange = diagnoseViewModel::onSymptomChange,
                            onObdCodeChange = diagnoseViewModel::onObdCodeChange,
                            onDrivingConditionChange = diagnoseViewModel::onDrivingConditionChange,
                            onApplyExample = diagnoseViewModel::applyExample,
                            onTestConnection = diagnoseViewModel::checkConnection,
                            onClearHealthCheck = diagnoseViewModel::clearHealthCheck,
                            onUpdateSettings = diagnoseViewModel::updateConnectionSettings,
                            onResetForm = diagnoseViewModel::resetForm,
                            onSubmit = diagnoseViewModel::submitDiagnosis,
                            bottomBar = bottomNav,
                        )

                        AppTab.HISTORY -> HistoryScreen(
                            records = historyRecords,
                            onSelectRecord = { selectedHistoryId = it },
                            onDeleteRecord = diagnoseViewModel::deleteHistoryRecord,
                            onClearAll = diagnoseViewModel::clearAllHistory,
                            onGoToDiagnose = { currentTab = AppTab.DIAGNOSE },
                            bottomBar = bottomNav,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AutoCareBottomBar(
    currentTab: AppTab,
    historyCount: Int,
    onSelectTab: (AppTab) -> Unit,
) {
    NavigationBar {
        NavigationBarItem(
            selected = currentTab == AppTab.DIAGNOSE,
            onClick = { onSelectTab(AppTab.DIAGNOSE) },
            icon = {
                Icon(
                    imageVector = Icons.Rounded.DirectionsCar,
                    contentDescription = null,
                )
            },
            label = { Text("Діагностика") },
        )
        NavigationBarItem(
            selected = currentTab == AppTab.HISTORY,
            onClick = { onSelectTab(AppTab.HISTORY) },
            icon = {
                BadgedBox(
                    badge = {
                        if (historyCount > 0) {
                            Badge { Text(historyCount.toString()) }
                        }
                    },
                ) {
                    Icon(
                        imageVector = Icons.Rounded.History,
                        contentDescription = null,
                    )
                }
            },
            label = { Text("Історія") },
        )
    }
}
