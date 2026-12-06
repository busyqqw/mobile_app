package com.autocare.ai.ui.diagnose

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.autocare.ai.data.remote.DiagnoseResult
import com.autocare.ai.data.remote.EngineOption

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DiagnoseScreen(
    uiState: DiagnoseFormState,
    onCarModelChange: (String) -> Unit,
    onEngineTypeSelected: (EngineOption) -> Unit,
    onMileageChange: (String) -> Unit,
    onSymptomChange: (String) -> Unit,
    onObdCodeChange: (String) -> Unit = {},
    onDrivingConditionChange: (String) -> Unit = {},
    onApplyExample: (String, EngineOption, String, String, String, String) -> Unit,
    onTestConnection: (String, String) -> Unit,
    onClearHealthCheck: () -> Unit,
    onUpdateSettings: (String, String) -> Unit,
    onResetForm: () -> Unit,
    onSubmit: () -> Unit,
    bottomBar: @Composable () -> Unit = {},
) {
    var showSettingsDialog by remember { mutableStateOf(false) }

    if (showSettingsDialog) {
        ConnectionSettingsDialog(
            currentBaseUrl = uiState.baseUrl,
            currentApiKey = uiState.customApiKey,
            healthCheckState = uiState.healthCheckState,
            onTestConnection = onTestConnection,
            onDismiss = {
                onClearHealthCheck()
                showSettingsDialog = false
            },
            onSave = { url, key ->
                onUpdateSettings(url, key)
                showSettingsDialog = false
            },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "AutoCare AI",
                            style = MaterialTheme.typography.headlineSmall,
                        )
                        Text(
                            text = if (uiState.hasCustomApiKey) {
                                "Власний API ключ активний"
                            } else {
                                "Первинна діагностика авто"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    if (uiState.hasCustomApiKey) {
                        Icon(
                            imageVector = Icons.Rounded.Key,
                            contentDescription = "Власний ключ підключено",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(end = 4.dp),
                        )
                    }
                    IconButton(onClick = { showSettingsDialog = true }) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = "Налаштування підключення",
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                ),
            )
        },
        bottomBar = bottomBar,
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            InputFormSection(
                uiState = uiState,
                onCarModelChange = onCarModelChange,
                onEngineTypeSelected = onEngineTypeSelected,
                onMileageChange = onMileageChange,
                onSymptomChange = onSymptomChange,
                onObdCodeChange = onObdCodeChange,
                onDrivingConditionChange = onDrivingConditionChange,
                onResetForm = onResetForm,
                onSubmit = onSubmit,
            )

            when (val state = uiState.screenState) {
                DiagnoseScreenState.Idle -> EmptyStateSection(
                    onSelectExample = onApplyExample,
                )

                DiagnoseScreenState.Loading -> LoadingStateSection()

                is DiagnoseScreenState.Error -> ErrorStateSection(
                    message = state.message,
                    onRetry = onSubmit,
                )

                is DiagnoseScreenState.InsufficientData -> InsufficientDataStateSection(
                    result = state.result,
                )

                is DiagnoseScreenState.Success -> DiagnosisResultCard(
                    result = state.result,
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InputFormSection(
    uiState: DiagnoseFormState,
    onCarModelChange: (String) -> Unit,
    onEngineTypeSelected: (EngineOption) -> Unit,
    onMileageChange: (String) -> Unit,
    onSymptomChange: (String) -> Unit,
    onObdCodeChange: (String) -> Unit,
    onDrivingConditionChange: (String) -> Unit,
    onResetForm: () -> Unit,
    onSubmit: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Дані автомобіля та симптом",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (uiState.canResetForm) {
                    TextButton(
                        onClick = onResetForm,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.RestartAlt,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Очистити")
                    }
                }
            }

            OutlinedTextField(
                value = uiState.carModel,
                onValueChange = onCarModelChange,
                label = { Text("Марка та рік (необов'язково)") },
                placeholder = { Text("Наприклад, Volkswagen Golf 2018") },
                singleLine = true,
                enabled = !uiState.isLoading,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth(),
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Тип двигуна",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    EngineOption.entries.forEach { option ->
                        FilterChip(
                            selected = uiState.engineType == option,
                            onClick = { onEngineTypeSelected(option) },
                            enabled = !uiState.isLoading,
                            label = { Text(option.labelUk) },
                        )
                    }
                }
            }

            OutlinedTextField(
                value = uiState.mileageText,
                onValueChange = onMileageChange,
                label = { Text("Пробіг (км)") },
                placeholder = { Text("Наприклад, 95000") },
                singleLine = true,
                enabled = !uiState.isLoading,
                isError = uiState.mileageError != null,
                supportingText = uiState.mileageError?.let { msg -> { Text(msg) } },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Next,
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            OutlinedTextField(
                value = uiState.symptom,
                onValueChange = onSymptomChange,
                label = { Text("Опис симптому або запит щодо ТО") },
                placeholder = { Text("Наприклад, скрип під час гальмування на малій швидкості") },
                minLines = 3,
                maxLines = 5,
                enabled = !uiState.isLoading,
                isError = uiState.symptomError != null,
                supportingText = uiState.symptomError?.let { msg -> { Text(msg) } },
                modifier = Modifier.fillMaxWidth(),
            )

            OutlinedTextField(
                value = uiState.obdCode,
                onValueChange = onObdCodeChange,
                label = { Text("Код OBD-II (необов'язково)") },
                placeholder = { Text("Наприклад, P0420") },
                singleLine = true,
                enabled = !uiState.isLoading,
                isError = uiState.obdCodeError != null,
                supportingText = uiState.obdCodeError?.let { msg -> { Text(msg) } },
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Characters,
                    imeAction = ImeAction.Next,
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = uiState.drivingCondition,
                    onValueChange = onDrivingConditionChange,
                    label = { Text("Умови появи (необов'язково)") },
                    placeholder = { Text("Наприклад, на холодну, після заправки") },
                    singleLine = true,
                    enabled = !uiState.isLoading,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth(),
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    listOf("На холодну", "Під час гальмування", "Після заправки").forEach { tag ->
                        val selected = uiState.drivingCondition.equals(tag, ignoreCase = true)
                        FilterChip(
                            selected = selected,
                            onClick = {
                                onDrivingConditionChange(if (selected) "" else tag)
                            },
                            enabled = !uiState.isLoading,
                            label = { Text(tag) },
                        )
                    }
                }
            }

            Button(
                onClick = onSubmit,
                enabled = !uiState.isLoading,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (uiState.isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Аналізуємо запит...")
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Отримати рекомендацію")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EmptyStateSection(
    onSelectExample: (String, EngineOption, String, String, String, String) -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.DirectionsCar,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp),
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Готовий до перевірки",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "Заповніть дані вище або оберіть один із типових прикладів для швидкого тесту.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                SuggestionChip(
                    onClick = {
                        onSelectExample(
                            "Mazda 3 2019",
                            EngineOption.PETROL,
                            "85000",
                            "Скрип при гальмуванні на малій швидкості",
                            "",
                            "Під час гальмування",
                        )
                    },
                    label = { Text("Скрип при гальмуванні") },
                )
                SuggestionChip(
                    onClick = {
                        onSelectExample(
                            "Skoda Octavia 2017",
                            EngineOption.DIESEL,
                            "160000",
                            "Загорівся індикатор Check Engine після заправки",
                            "P0420",
                            "Після заправки",
                        )
                    },
                    label = { Text("Check Engine (P0420)") },
                )
                SuggestionChip(
                    onClick = {
                        onSelectExample(
                            "Toyota Corolla 2021",
                            EngineOption.HYBRID,
                            "90000",
                            "Що потрібно перевірити під час планового ТО на 90 000 км",
                            "",
                            "",
                        )
                    },
                    label = { Text("Планове ТО") },
                )
            }
        }
    }
}

@Composable
private fun LoadingStateSection() {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(24.dp),
                strokeWidth = 3.dp,
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "AI формує рекомендацію",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "Оцінюємо ймовірні причини та готуємо чекліст перевірок...",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ErrorStateSection(
    message: String,
    onRetry: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Не вдалося виконати аналіз",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }
            OutlinedButton(
                onClick = onRetry,
                modifier = Modifier.align(Alignment.End),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Повторити")
            }
        }
    }
}

@Composable
private fun InsufficientDataStateSection(
    result: DiagnoseResult,
) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                Text(
                    text = "Потрібно уточнити дані",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
            Text(
                text = result.summary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            if (result.clarifyingQuestions.isNotEmpty()) {
                Text(
                    text = "Що варто додати у форму вище:",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                result.clarifyingQuestions.forEachIndexed { idx, question ->
                    Text(
                        text = "${idx + 1}. $question",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }
            Text(
                text = "Цей запис не збережено в історію — уточніть опис або код OBD-II та надішліть повторно.",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
    }
}
