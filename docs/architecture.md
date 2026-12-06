# Архітектура проєкту — AutoCare AI

Цей документ описує фактичну архітектуру після Лабораторної роботи №2.

## Схема потоку даних

```mermaid
flowchart LR
    User["Водій (Android UI)"] --> Screen["DiagnoseScreen (Jetpack Compose / Material 3)"]
    Screen --> Dialog["ConnectionSettingsDialog (URL + опц. X-Gemini-Api-Key)"]
    Screen --> VM["DiagnoseViewModel (DiagnoseFormState / StateFlow)"]
    VM --> Repo["NetworkDiagnoseRepository (Retrofit + OkHttp + Gson)"]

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
- `MainActivity.kt` — вмикає `enableEdgeToEdge()`, застосовує `AutoCareTheme` і підключає `DiagnoseViewModel`.
- `ui/theme/` (`Color.kt`, `Theme.kt`, `Type.kt`) — палітра Material 3 (світла й темна теми) без жорстко зашитих кольорів у Composable.
- `ui/diagnose/DiagnoseUiState.kt` — `DiagnoseFormState` і `DiagnoseScreenState` (`Idle`, `Loading`, `Success`, `Error`).
- `ui/diagnose/DiagnoseViewModel.kt` — валідація полів, захист від подвійного кліку (`isLoading`), запуск запитів у `viewModelScope`.
- `ui/diagnose/DiagnoseScreen.kt` — головний екран з `Scaffold`, `TopAppBar`, формою вводу, прикладами-чипами та відображенням 4 станів.
- `ui/diagnose/ConnectionSettingsDialog.kt` — модальний діалог для вибору адреси сервера (`127.0.0.1:8000/` або `10.0.2.2:8000/`) і вводу необов'язкового ключа в межах сесії.
- `data/remote/` (`DiagnoseDto.kt`, `AutoCareApi.kt`, `NetworkModule.kt`) — HTTP-клієнт Retrofit/OkHttp з таймаутами `15/55/15` с, логуванням `Level.BASIC` (без заголовків) і захистом від пошкодженого JSON (`toDomainOrNull()`).

### 2. Серверна частина (`backend/`)
- `app/config.py` — `Settings` на базі `pydantic-settings`, читає `.env` з `App/` або `App/backend/`.
- `app/schemas.py` — моделі `HealthResponse`, `DiagnoseRequest`, `DiagnoseResponse`, `ErrorResponse`.
- `app/main.py` — FastAPI-застосунок із `GET /health`, `POST /diagnose` та глобальними обробниками винятків (`AIServiceError`, `RequestValidationError`, `HTTPException`, `Exception`).
- `app/services/ai_service.py` — формування промпту, виклик Gemini `generateContent`, автоповтор при `500/502/503` і пошук моделі при `404`.
- `start_backend.bat` — скрипт швидкого запуску сервера на Windows разом з `adb reverse tcp:8000 tcp:8000`.
