# Архітектура проєкту — AutoCare AI

Цей документ описує фактичну архітектуру після Лабораторної роботи №4.

## Схема потоку даних

```mermaid
flowchart LR
    User["Водій (Android UI)"] --> Screen["DiagnoseScreen / HistoryScreen / HistoryDetailScreen"]
    Screen --> Dialog["ConnectionSettingsDialog (URL + опц. X-Gemini-Api-Key)"]
    Screen --> VM["DiagnoseViewModel (DiagnoseFormState / History StateFlow)"]
    VM --> Repo["NetworkDiagnoseRepository (Retrofit + OkHttp + Gson)"]
    VM --> LocalRepo["RoomHistoryRepository (DiagnosisHistoryDao -> SQLite)"]

    Repo <-->|"HTTP / JSON via adb reverse (127.0.0.1:8000)"| API["FastAPI (backend/app/main.py)"]

    subgraph Backend["Серверна частина (Python / FastAPI)"]
        API --> Schemas["Pydantic (schemas.py)"]
        API --> AIService["ai_service.py (Prompt + Retry + Discovery)"]
        Env[".env / Settings (config.py)"] -.-> AIService
    end

    AIService <-->|"HTTPS + x-goog-api-key"| Gemini["Google Gemini API (gemini-4-hydrogen)"]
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
- `app/config.py` — `Settings` на базі `pydantic-settings`, читає `.env` з `App/` або `App/backend/`.
- `app/schemas.py` — моделі `HealthResponse`, `DiagnoseRequest`, `DiagnoseResponse`, `ErrorResponse`.
- `app/main.py` — FastAPI-застосунок із `GET /health`, `POST /diagnose` та глобальними обробниками винятків (`AIServiceError`, `RequestValidationError`, `HTTPException`, `Exception`).
- `app/services/ai_service.py` — формування промпту, виклик Gemini `generateContent`, автоповтор при `500/502/503` і пошук моделі при `404`.
- `start_backend.bat` — скрипт швидкого запуску сервера на Windows разом з `adb reverse tcp:8000 tcp:8000`.
