# Тестування — AutoCare AI

## Автоматичні тести Backend (`App/backend/`)
Запуск з каталогу `App/backend`:
```powershell
.\.venv\Scripts\pytest.exe -v
```
Поточний набір на бекенді (25 тестів без реальних викликів зовнішнього AI API):
- `tests/test_api.py` (17 тестів з `TestClient`, `MockAIProvider` або мокуванням `httpx.AsyncClient`):
  - `GET /health` без секретів, розпізнавання заголовка `X-Gemini-Api-Key` та режим `AI_PROVIDER=mock`;
  - валідація `422 VALIDATION_ERROR` (зокрема невалідний `obd_code`), відсутність ключа `503 AI_KEY_MISSING`, помилка авторизації `502 AI_AUTH_ERROR`;
  - автоповтор при `503`, резервний пошук моделі при `404`;
  - контекст `obd_code` (`P0420`) + `driving_condition`, розпізнавання розмитого запиту як `insufficient_data` (у `Mock` і `Gemini`);
  - прокидання клієнтського `X-Request-Id` та генерація `request_id` у відповідях про помилки (`429 AI_RATE_LIMIT`);
  - фабрика `get_ai_provider` для перемикання `mock` / `gemini`.
- `tests/test_diagnosis_service.py` (8 модульних тестів `DiagnosisService` без HTTP і мережі):
  - метадані `get_health()` від `MockAIProvider`;
  - детермінована оцінка терміновості (`high`, `medium`, `low`) за описом симптому й кодом `P0300`;
  - повернення `insufficient_data` для неконкретного опису без плутання `"авто"` з `"ТО"`;
  - прозоре прокидання доменного винятку `AITimeoutError`;
  - взаємозамінність через довільну реалізацію контракту `AIProvider`.

## Автоматичні тести Mobile (`App/mobile/`)
Клас `app/src/test/java/com/autocare/ai/DiagnoseViewModelTest.kt` (9 тестів):
- порожні поля та некоректний код OBD-II блокуються локально без виклику репозиторію;
- валідний запит переводить стан у `Success` і дозволяє повторні запити;
- стан `InsufficientData` коректно відображає уточнювальні запитання й не зберігається в Room;
- неповний або битий `DiagnoseResponseDto` безпечно повертає `null` у `toDomainOrNull()`, а валідний `insufficient_data` розпізнається коректно;
- `checkConnection` коректно переходить у стани `Connected` і `Failed`;
- `resetForm` очищає форму, OBD-II і результат, не видаляючи URL і ключ сесії;
- у `HistoryRepository` зберігаються лише успішні результати `ready` (помилки ігноруються), а видалення видаляє запис;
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
7. Перехід у фон і повернення (`ViewModel` зберігає стан форми та результату без втрат).
8. Непридатний / оффтоп-запит (`result_status = "insufficient_data"` -> картка уточнення без запису в Room).
9. Некоректний формат API-ключа в заголовку (захист від не-ASCII символів і переносів рядка у `NetworkModule.sanitizeApiKey`).
10. Встановлення та запуск `app-debug.apk` (`adb install -r app-debug.apk`, Android 17 emulator `sdk_gphone64_x86_64`).

*(Примітка: перевірка відмови в runtime-дозволах замінена на сценарій №9, оскільки у `AndroidManifest.xml` використовується лише стандартний `INTERNET` без запиту чутливих системних дозволів.)*
