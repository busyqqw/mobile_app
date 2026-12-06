package com.autocare.ai

import com.autocare.ai.data.remote.DiagnoseRepository
import com.autocare.ai.data.remote.DiagnoseRequestDto
import com.autocare.ai.data.remote.DiagnoseResponseDto
import com.autocare.ai.data.remote.DiagnoseResult
import com.autocare.ai.data.remote.EngineOption
import com.autocare.ai.data.remote.HealthStatus
import com.autocare.ai.data.remote.UrgencyLevel
import com.autocare.ai.data.remote.toDomainOrNull
import com.autocare.ai.ui.diagnose.DiagnoseScreenState
import com.autocare.ai.ui.diagnose.DiagnoseViewModel
import com.autocare.ai.ui.diagnose.HealthCheckState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DiagnoseViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `empty fields fail validation without calling repository`() = runTest {
        var called = false
        val fakeRepo = object : DiagnoseRepository {
            override suspend fun analyze(
                baseUrl: String,
                apiKey: String?,
                request: DiagnoseRequestDto,
            ): Result<DiagnoseResult> {
                called = true
                return Result.failure(IllegalStateException("Should not be called"))
            }

            override suspend fun checkHealth(
                baseUrl: String,
                apiKey: String?,
            ): Result<HealthStatus> = Result.failure(IllegalStateException("Unused"))
        }

        val vm = DiagnoseViewModel(fakeRepo)
        vm.submitDiagnosis()
        advanceUntilIdle()

        assertEquals(false, called)
        assertTrue(vm.uiState.value.mileageError != null)
        assertTrue(vm.uiState.value.symptomError != null)
        assertEquals(DiagnoseScreenState.Idle, vm.uiState.value.screenState)
    }

    @Test
    fun `valid input transitions to Success and supports repeated request`() = runTest {
        var callCount = 0
        val fakeRepo = object : DiagnoseRepository {
            override suspend fun analyze(
                baseUrl: String,
                apiKey: String?,
                request: DiagnoseRequestDto,
            ): Result<DiagnoseResult> {
                callCount += 1
                return Result.success(
                    DiagnoseResult(
                        urgency = UrgencyLevel.MEDIUM,
                        summary = "Відповідь №$callCount для ${request.symptom}",
                        possibleCauses = listOf("Причина 1"),
                        checklist = listOf("Крок 1"),
                        disclaimer = "Зверніться на СТО",
                        processingMs = 120,
                    ),
                )
            }

            override suspend fun checkHealth(
                baseUrl: String,
                apiKey: String?,
            ): Result<HealthStatus> = Result.failure(IllegalStateException("Unused"))
        }

        val vm = DiagnoseViewModel(fakeRepo)
        vm.onEngineTypeSelected(EngineOption.DIESEL)
        vm.onMileageChange("120000")
        vm.onSymptomChange("Скрип гальм на малій швидкості")
        vm.submitDiagnosis()
        advanceUntilIdle()

        val firstState = vm.uiState.value.screenState
        assertTrue(firstState is DiagnoseScreenState.Success)
        assertTrue((firstState as DiagnoseScreenState.Success).result.summary.contains("Відповідь №1"))

        vm.onSymptomChange("Вібрація керма після 90 км/год")
        vm.submitDiagnosis()
        advanceUntilIdle()

        val secondState = vm.uiState.value.screenState
        assertTrue(secondState is DiagnoseScreenState.Success)
        assertTrue((secondState as DiagnoseScreenState.Success).result.summary.contains("Відповідь №2"))
        assertEquals(2, callCount)
    }

    @Test
    fun `malformed or incomplete dto returns null safely`() {
        val incomplete = DiagnoseResponseDto(
            urgency = "unknown",
            summary = "   ",
            possibleCauses = emptyList(),
            checklist = null,
            disclaimer = null,
            processingMs = -5,
        )
        assertNull(incomplete.toDomainOrNull())
    }

    @Test
    fun `checkConnection handles success and failure states`() = runTest {
        var shouldFail = false
        val fakeRepo = object : DiagnoseRepository {
            override suspend fun analyze(
                baseUrl: String,
                apiKey: String?,
                request: DiagnoseRequestDto,
            ): Result<DiagnoseResult> = Result.failure(IllegalStateException("Unused"))

            override suspend fun checkHealth(
                baseUrl: String,
                apiKey: String?,
            ): Result<HealthStatus> = if (shouldFail) {
                Result.failure(IllegalStateException("Сервер не відповідає"))
            } else {
                Result.success(HealthStatus(aiConfigured = true, keySource = "header", model = "gemini-4-hydrogen"))
            }
        }

        val vm = DiagnoseViewModel(fakeRepo)
        vm.checkConnection("http://127.0.0.1:8000/", "key")
        advanceUntilIdle()

        val connected = vm.uiState.value.healthCheckState
        assertTrue(connected is HealthCheckState.Connected)
        assertEquals("gemini-4-hydrogen", (connected as HealthCheckState.Connected).status.model)

        shouldFail = true
        vm.checkConnection("http://127.0.0.1:8000/", "")
        advanceUntilIdle()

        val failed = vm.uiState.value.healthCheckState
        assertTrue(failed is HealthCheckState.Failed)
        assertEquals("Сервер не відповідає", (failed as HealthCheckState.Failed).message)
    }

    @Test
    fun `resetForm clears inputs and result while keeping connection settings`() = runTest {
        val fakeRepo = object : DiagnoseRepository {
            override suspend fun analyze(
                baseUrl: String,
                apiKey: String?,
                request: DiagnoseRequestDto,
            ): Result<DiagnoseResult> = Result.success(
                DiagnoseResult(
                    urgency = UrgencyLevel.LOW,
                    summary = "Ок",
                    possibleCauses = listOf("Причина"),
                    checklist = listOf("Крок"),
                    disclaimer = "Дисклеймер",
                    processingMs = 50,
                ),
            )

            override suspend fun checkHealth(
                baseUrl: String,
                apiKey: String?,
            ): Result<HealthStatus> = Result.failure(IllegalStateException("Unused"))
        }

        val vm = DiagnoseViewModel(fakeRepo)
        vm.updateConnectionSettings("http://127.0.0.1:8000/", "my-session-key")
        vm.onCarModelChange("Toyota Corolla")
        vm.onMileageChange("90000")
        vm.onSymptomChange("Планове ТО на 90 000 км")
        vm.submitDiagnosis()
        advanceUntilIdle()

        assertTrue(vm.uiState.value.screenState is DiagnoseScreenState.Success)

        vm.resetForm()
        assertEquals("", vm.uiState.value.carModel)
        assertEquals("", vm.uiState.value.mileageText)
        assertEquals("", vm.uiState.value.symptom)
        assertEquals(DiagnoseScreenState.Idle, vm.uiState.value.screenState)
        assertEquals("my-session-key", vm.uiState.value.customApiKey)
        assertEquals("http://127.0.0.1:8000/", vm.uiState.value.baseUrl)
    }
}
