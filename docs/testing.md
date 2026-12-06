# Тестування — AutoCare AI

## Автоматичні тести Backend (`App/backend/`)
Запуск з каталогу `App/backend`:
```powershell
.\.venv\Scripts\pytest.exe -v
```
Поточний набір у `tests/test_api.py` (9 тестів, із мокуванням `httpx.AsyncClient`):
- `GET /health` не розкриває секретів (`ai_configured` без ключа, `key_source`, `model`).
- `GET /health` розпізнає ключ у заголовку `X-Gemini-Api-Key`, не витікаючи його у відповідь.
- Валідація відхиляє порожній `symptom` та від'ємний `mileage_km` (`422 VALIDATION_ERROR`).
- Запит без ключа повертає `503 AI_KEY_MISSING`.
- Успішний запит із заголовком `X-Gemini-Api-Key`.
- Помилка авторизації провайдера (`403`) не витікає ключ або traceback (`502 AI_AUTH_ERROR`).
- Автоповтор через пошук резервної моделі на `404`.
- Автоповтор при тимчасовому `503`.

## Автоматичні тести Mobile (`App/mobile/`)
Клас `app/src/test/java/com/autocare/ai/DiagnoseViewModelTest.kt` (7 тестів):
- порожні поля блокуються локально без виклику репозиторію;
- валідний запит переводить стан у `Success` і дозволяє повторні запити;
- неповний або битий `DiagnoseResponseDto` безпечно повертає `null` у `toDomainOrNull()`;
- `checkConnection` коректно переходить у стани `Connected` і `Failed`;
- `resetForm` очищає форму та результат, не видаляючи URL і ключ сесії;
- у `HistoryRepository` зберігаються лише успішні результати (помилки ігноруються), а видалення видаляє запис;
- `HistoryMapper` коректно конвертує `DiagnosisHistoryEntity ↔ DiagnosisHistoryRecord`.

Команда збірки APK:
```powershell
cd App\mobile
.\gradlew.bat assembleDebug
```
*(Примітка: на Windows модульні тести `:app:testDebugUnitTest` у Gradle 9.6 необхідно запускати з ASCII-шляху, наприклад через `subst M: <шлях_до_App\mobile>`.)*

## Обов'язкові ручні сценарії перевірки
1. Коректні дані (`POST /diagnose` -> `200 OK` -> відображення результату).
2. Порожні дані (підказки під полями без мережевого запиту).
3. Недоступний бекенд (зупинений `uvicorn` -> екран помилки з кнопкою «Повторити»).
4. Помилка AI (`503` без ключа або `502` -> зрозуміле повідомлення без stack trace).
5. Некоректний JSON (захист на рівні `NetworkModule` і `toDomainOrNull()`).
6. Повторний запит без перезапуску додатку.
