package com.autocare.ai.ui.diagnose

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.autocare.ai.BuildConfig
import com.autocare.ai.data.remote.NetworkDiagnoseRepository

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ConnectionSettingsDialog(
    currentBaseUrl: String,
    currentApiKey: String,
    onDismiss: () -> Unit,
    onSave: (baseUrl: String, apiKey: String) -> Unit,
) {
    var urlInput by remember(currentBaseUrl) { mutableStateOf(currentBaseUrl) }
    var apiKeyInput by remember(currentApiKey) { mutableStateOf(currentApiKey) }
    var keyVisible by remember { mutableStateOf(false) }
    var urlError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Налаштування підключення",
                style = MaterialTheme.typography.titleMedium,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = urlInput,
                    onValueChange = {
                        urlInput = it
                        urlError = null
                    },
                    label = { Text("Адреса сервера (Backend URL)") },
                    placeholder = { Text(BuildConfig.DEFAULT_BASE_URL) },
                    isError = urlError != null,
                    supportingText = urlError?.let { msg -> { Text(msg) } },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    FilterChip(
                        selected = urlInput.trim().startsWith("http://127.0.0.1"),
                        onClick = {
                            urlInput = "http://127.0.0.1:8000/"
                            urlError = null
                        },
                        label = { Text("ADB / USB (127.0.0.1)") },
                    )
                    FilterChip(
                        selected = urlInput.trim().startsWith("http://10.0.2.2"),
                        onClick = {
                            urlInput = "http://10.0.2.2:8000/"
                            urlError = null
                        },
                        label = { Text("Емулятор (10.0.2.2)") },
                    )
                }

                OutlinedTextField(
                    value = apiKeyInput,
                    onValueChange = { apiKeyInput = it },
                    label = { Text("Gemini API ключ (необов'язково)") },
                    placeholder = { Text("Залиште порожнім, якщо ключ у .env") },
                    singleLine = true,
                    visualTransformation = if (keyVisible) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    trailingIcon = {
                        IconButton(onClick = { keyVisible = !keyVisible }) {
                            Icon(
                                imageVector = if (keyVisible) {
                                    Icons.Rounded.VisibilityOff
                                } else {
                                    Icons.Rounded.Visibility
                                },
                                contentDescription = if (keyVisible) "Приховати ключ" else "Показати ключ",
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )

                Text(
                    text = "Ключ використовується лише у поточній сесії та передається на ваш бекенд без збереження у коді.",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val normalized = NetworkDiagnoseRepository.normalizeBaseUrl(urlInput)
                    if (normalized == null) {
                        urlError = "Адреса має починатися з http:// або https://"
                    } else {
                        onSave(normalized, apiKeyInput.trim())
                    }
                },
            ) {
                Text("Зберегти")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Скасувати")
            }
        },
    )
}
