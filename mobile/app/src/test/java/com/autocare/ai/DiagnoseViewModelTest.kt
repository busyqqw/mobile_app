package com.autocare.ai

import com.autocare.ai.data.local.DiagnosisHistoryEntity
import com.autocare.ai.data.local.DiagnosisHistoryRecord
import com.autocare.ai.data.local.HistoryMapper
import com.autocare.ai.data.local.HistoryRepository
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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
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

    private class FakeHistoryRepository : HistoryRepository {
        private val records = MutableStateFlow<List<DiagnosisHistoryRecord>>(emptyList())
        private var nextId = 1L

        override fun observeHistory(): Flow<List<DiagnosisHistoryRecord>> = records

        override suspend fun saveDiagnosis(
            carModel: String,
            engineOption: EngineOption,
            mileageKm: Int,
            symptom: String,
            result: DiagnoseResult,
        ): Long {
            val id = nextId++
            val record = DiagnosisHistoryRecord(
                id = id,
                createdAtMillis = 1_700_000_000_000L + id,
                carModel = carModel.trim(),
                engineTypeLabel = engineOption.labelUk,
                mileageKm = mileageKm,
                symptom = symptom.trim(),
                result = result,
                status = DiagnosisHistoryEntity.STATUS_DONE,
            )
            // Найновіші записи зверху, як у Room-запиті ORDER BY createdAtMillis DESC, id DESC
            records.value = listOf(record) + records.value
            return id
        }

        override suspend fun deleteRecord(id: Long) {
            records.value = records.value.filterNot { it.id == id }
        }

        override suspend fun clearHistory() {
            records.value = emptyList()
        }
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

    @Test
    fun `only successful responses are saved to history and failures are skipped`() = runTest {
        var failNext = true
        val fakeRepo = object : DiagnoseRepository {
            override suspend fun analyze(
                baseUrl: String,
                apiKey: String?,
                request: DiagnoseRequestDto,
            ): Result<DiagnoseResult> = if (failNext) {
                Result.failure(IllegalStateException("Бекенд недоступний"))
            } else {
                Result.success(
                    DiagnoseResult(
                        urgency = UrgencyLevel.HIGH,
                        summary = "Зупиніть авто для ${request.symptom}",
                        possibleCauses = listOf("Витік оливи"),
                        checklist = listOf("Перевірити рівень"),
                        disclaimer = "На СТО",
                        processingMs = 210,
                    ),
                )
            }

            override suspend fun checkHealth(
                baseUrl: String,
                apiKey: String?,
            ): Result<HealthStatus> = Result.failure(IllegalStateException("Unused"))
        }

        val fakeHistory = FakeHistoryRepository()
        val vm = DiagnoseViewModel(fakeRepo, fakeHistory)
        val collectJob = backgroundScope.launch { vm.historyRecords.collect {} }

        vm.onCarModelChange("VW Passat 2016")
        vm.onEngineTypeSelected(EngineOption.DIESEL)
        vm.onMileageChange("210000")
        vm.onSymptomChange("Запах горілого мастила")
        vm.submitDiagnosis()
        advanceUntilIdle()

        assertTrue(vm.uiState.value.screenState is DiagnoseScreenState.Error)
        assertEquals(0, fakeHistory.observeHistory().first().size)

        failNext = false
        vm.submitDiagnosis()
        advanceUntilIdle()

        val saved = fakeHistory.observeHistory().first()
        assertEquals(1, saved.size)
        assertEquals(DiagnosisHistoryEntity.STATUS_DONE, saved[0].status)
        assertEquals("VW Passat 2016", saved[0].carModel)
        assertEquals(UrgencyLevel.HIGH, saved[0].result.urgency)

        vm.deleteHistoryRecord(saved[0].id)
        advanceUntilIdle()
        assertEquals(0, fakeHistory.observeHistory().first().size)

        collectJob.cancel()
    }

    @Test
    fun `history mapper round-trips entity and domain accurately`() {
        val result = DiagnoseResult(
            urgency = UrgencyLevel.LOW,
            summary = "Плановий огляд",
            possibleCauses = listOf("Регламент ТО", "Сезонна перевірка"),
            checklist = listOf("Перевірити мастило", "Оглянути фільтри"),
            disclaimer = "Рекомендація",
            processingMs = 450,
        )
        val entity = HistoryMapper.toEntity(
            carModel = "Toyota Corolla 2021",
            engineOption = EngineOption.HYBRID,
            mileageKm = 90000,
            symptom = "Планове ТО на 90 000 км",
            result = result,
            createdAtMillis = 123456789L,
        )
        val domain = HistoryMapper.toDomain(entity.copy(id = 42L))

        assertEquals(42L, domain.id)
        assertEquals("Toyota Corolla 2021 • Гібрид • 90000 км", domain.shortVehicleSummary())
        assertEquals(UrgencyLevel.LOW, domain.result.urgency)
        assertEquals(listOf("Регламент ТО", "Сезонна перевірка"), domain.result.possibleCauses)
        assertEquals(listOf("Перевірити мастило", "Оглянути фільтри"), domain.result.checklist)
        assertEquals(DiagnosisHistoryEntity.STATUS_DONE, domain.status)
    }

    @Test
    fun `invalid obd code blocks submit locally without calling repository`() = runTest {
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
        vm.onMileageChange("85000")
        vm.onSymptomChange("Горить індикатор Check Engine")
        vm.onObdCodeChange("Z999")
        vm.submitDiagnosis()
        advanceUntilIdle()

        assertEquals(false, called)
        assertTrue(vm.uiState.value.obdCodeError != null)
        assertEquals(DiagnoseScreenState.Idle, vm.uiState.value.screenState)
    }

    @Test
    fun `insufficient data result renders InsufficientData state and skips history`() = runTest {
        var capturedRequest: DiagnoseRequestDto? = null
        val fakeRepo = object : DiagnoseRepository {
            override suspend fun analyze(
                baseUrl: String,
                apiKey: String?,
                request: DiagnoseRequestDto,
            ): Result<DiagnoseResult> {
                capturedRequest = request
                return Result.success(
                    DiagnoseResult(
                        urgency = UrgencyLevel.LOW,
                        summary = "Потрібно уточнити вузол та умови прояву.",
                        possibleCauses = emptyList(),
                        checklist = emptyList(),
                        disclaimer = "Доповніть запит",
                        processingMs = 8,
                        resultStatus = "insufficient_data",
                        clarifyingQuestions = listOf("Де саме виникає шум?"),
                    ),
                )
            }

            override suspend fun checkHealth(
                baseUrl: String,
                apiKey: String?,
            ): Result<HealthStatus> = Result.failure(IllegalStateException("Unused"))
        }

        val fakeHistory = FakeHistoryRepository()
        val vm = DiagnoseViewModel(fakeRepo, fakeHistory)
        val collectJob = backgroundScope.launch { vm.historyRecords.collect {} }

        vm.onMileageChange("90000")
        vm.onSymptomChange("Щось не так з авто")
        vm.onDrivingConditionChange("На холодну")
        vm.submitDiagnosis()
        advanceUntilIdle()

        assertEquals("На холодну", capturedRequest?.drivingCondition)
        val screenState = vm.uiState.value.screenState
        assertTrue(screenState is DiagnoseScreenState.InsufficientData)
        assertEquals(
            listOf("Де саме виникає шум?"),
            (screenState as DiagnoseScreenState.InsufficientData).result.clarifyingQuestions,
        )
        assertEquals(0, fakeHistory.observeHistory().first().size)

        val validInsufficientDto = DiagnoseResponseDto(
            urgency = "low",
            summary = "Уточніть дані",
            possibleCauses = emptyList(),
            checklist = emptyList(),
            disclaimer = "Примітка",
            processingMs = 5,
            resultStatus = "insufficient_data",
            clarifyingQuestions = listOf("Опишіть умови"),
        )
        assertTrue(validInsufficientDto.toDomainOrNull()?.isInsufficientData == true)

        val brokenInsufficientDto = validInsufficientDto.copy(clarifyingQuestions = emptyList())
        assertNull(brokenInsufficientDto.toDomainOrNull())

        collectJob.cancel()
    }
}
