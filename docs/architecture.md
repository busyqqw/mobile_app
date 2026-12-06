# Архітектура проєкту — AutoCare AI

Цей документ описує фактичну архітектуру після Лабораторної роботи №6 (Варіант А: розширення діагностики через контекст OBD-II / умов прояву та обробку недостатніх даних).

## Схема потоку даних

```mermaid
flowchart LR
    User["Водій (Android UI)"] --> Screen["DiagnoseScreen / HistoryScreen / HistoryDetailScreen"]
    Screen --> Dialog["ConnectionSettingsDialog (URL + опц. X-Gemini-Api-Key)"]
    Screen --> VM["DiagnoseViewModel (DiagnoseFormState / History StateFlow)"]
    VM --> Repo["NetworkDiagnoseRepository (Retrofit + OkHttp + Gson)"]
    VM --> LocalRepo["RoomHistoryRepository (DiagnosisHistoryDao -> SQLite)"]

    Repo <-->|"HTTP / JSON + X-Request-Id via adb reverse (127.0.0.1:8000)"| MW["FastAPI Middleware (request_id + timing log)"]

    subgraph Backend["Серверна частина (Python / FastAPI: API -> Service -> Domain -> Infrastructure)"]
        MW --> Router["API Router (api/routes/diagnostics.py)"]
        Router --> Errors["Error Handlers (api/error_handlers.py)"]
        Router -->|"Depends"| DI["DI Container (api/dependencies.py)"]
        DI --> Service["Application Service (services/diagnosis_service.py)"]
        Service --> Domain["Domain Layer (models, errors, AIProvider Protocol)"]
        DI -->|"AI_PROVIDER=gemini"| GeminiProv["GeminiAIProvider (infrastructure/providers)"]
        DI -->|"AI_PROVIDER=mock"| MockProv["MockAIProvider (infrastructure/providers)"]
        Env[".env / Settings (core/config.py)"] -.-> DI
    end

    GeminiProv <-->|"HTTPS + x-goog-api-key"| Gemini["Google Gemini API (gemini-4-hydrogen)"]
```

## Фактичні компоненти

### 1. Мобільний клієнт (`mobile/`)
- `MainActivity.kt` — вмикає `enableEdgeToEdge()`, підключає `DiagnoseViewModel` через `provideFactory` з Room DAO та керує вкладками `NavigationBar` («Діагностика» / «Історія») і переходом до деталей запису.
- `ui/theme/` (`Color.kt`, `Theme.kt`, `Type.kt`) — палітра Material 3 (світла й темна теми) без жорстко зашитих кольорів у Composable.
- `ui/diagnose/DiagnoseUiState.kt` — `DiagnoseFormState`, `DiagnoseScreenState` (`Idle`, `Loading`, `Success`, `Error`) та `HealthCheckState`.
- `ui/diagnose/DiagnoseViewModel.kt` — валідація полів, захист від подвійного кліку (`isLoading`), виклики API, збереження лише успішних результатів у `HistoryRepository` та видалення/очищення історії.
- `ui/diagnose/DiagnoseScreen.kt` та `DiagnosisResultCard.kt` — головний екран діагностики та спільна картка результату (`UrgencyBadge`, висновок, причини, чекліст).
- `ui/history/HistoryScreen.kt` та `HistoryDetailScreen.kt` — список історії у зворотному хронологічному порядку, порожній стан, діалог підтвердження очищення та перегляд історичних деталей.
- `ui/diagnose/ConnectionSettingsDialog.kt` — модальний діалог для вибору адреси сервера (`127.0.0.1:8000/` або `10.0.2.2:8000/`), перевірки `GET /health` і вводу необов'язкового ключа в межах сесії.
- `data/local/` (`DiagnosisHistoryEntity.kt`, `DiagnosisHistoryDao.kt`, `AutoCareDatabase.kt`, `HistoryRepository.kt`) — локальне сховище Room (`autocare_ai.db`) та мапінг `Entity ↔ Domain`.
- `data/remote/` (`DiagnoseDto.kt`, `AutoCareApi.kt`, `NetworkModule.kt`) — HTTP-клієнт Retrofit/OkHttp з таймаутами `15/55/15` с, логуванням `Level.BASIC` (без заголовків) і захистом від пошкодженого JSON (`toDomainOrNull()`).

### 2. Серверна частина (`backend/`)
- `app/core/config.py` — централізовані `Settings` (`pydantic-settings`), підтримують `AI_PROVIDER` (`gemini` | `mock`), `GEMINI_API_KEY`, `GEMINI_MODEL`, `REQUEST_TIMEOUT_SECONDS`.
- `app/domain/models.py` — чисті доменні dataclass-моделі (`DiagnosisInput`, `DiagnosisOutput`, `HealthInfo`) без залежності від FastAPI чи зовнішніх SDK.
- `app/domain/errors.py` — доменна ієрархія помилок (`DomainError`, `AIKeyMissingError`, `AIAuthError`, `AIBadRequestError`, `AIModelNotFoundError`, `AIRateLimitError`, `AITimeoutError`, `AIProviderUnavailableError`, `AIInvalidResponseError`).
- `app/domain/interfaces.py` — контракт `AIProvider` (`Protocol`) для взаємозамінності реального та mock-провайдера.
- `app/infrastructure/providers/gemini_provider.py` — реальний адаптер `GeminiAIProvider` (генерація, `thinkingLevel: "LOW"`, автоповтор при `500/502/503` і model discovery при `404/5xx`).
- `app/infrastructure/providers/mock_provider.py` — автономний `MockAIProvider` із детермінованими відповідями українською та підтримкою симуляції доменних збоїв у тестах.
- `app/services/diagnosis_service.py` — `DiagnosisService`, що координує сценарії `get_health()` та `diagnose()` через інжектований `AIProvider`.
- `app/api/dependencies.py` — фабрики FastAPI `Depends` (`get_ai_provider`, `get_diagnosis_service`).
- `app/api/error_handlers.py` — централізований мапінг `DomainError -> HTTP статус` і `ErrorResponse` з `request_id`.
- `app/api/routes/diagnostics.py` — `APIRouter` з ендпоїнтами `GET /health` та `POST /diagnose`.
- `app/schemas.py` — Pydantic-моделі транспортного контракту (`HealthResponse`, `DiagnoseRequest`, `DiagnoseResponse`, `ErrorResponse`).
- `app/main.py` — тонкий Composition Root (`create_app`), який підключає `request_id` HTTP middleware (заголовок `X-Request-Id` і логування тривалості), обробники помилок та маршрути.
- `start_backend.bat` — скрипт швидкого запуску сервера на Windows разом з `adb reverse tcp:8000 tcp:8000`.
