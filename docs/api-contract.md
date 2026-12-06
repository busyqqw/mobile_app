# API-контракт — AutoCare AI

Базова локальна адреса за замовчуванням: `http://127.0.0.1:8000/` (через `adb reverse tcp:8000 tcp:8000`) або `http://10.0.2.2:8000/`.

## 1. `GET /health`
Перевіряє доступність бекенду, активну модель та джерело AI-ключа (без розкриття самого секрету).

**Заголовки:**
- `X-Gemini-Api-Key: <ключ>` *(необов'язковий; для перевірки ключа, введеного в мобільному додатку)*
- `X-Request-Id: <ідентифікатор>` *(необов'язковий; якщо не передано або містить неприпустимі символи, генерується сервером автоматично)*

**Успішна відповідь (`200 OK`, із заголовком `X-Request-Id`):**
```json
{
  "status": "ok",
  "service": "autocare-ai-backend",
  "version": "0.1.0",
  "ai_configured": false,
  "key_source": "none",
  "model": "gemini-4-hydrogen",
  "provider": "gemini"
}
```
Значення `key_source`: `"none"` | `"env"` | `"header"` | `"mock"`. Значення `provider`: `"gemini"` | `"mock"`.

## 2. `POST /diagnose`
Виконує первинний AI-аналіз симптому несправності чи питання щодо ТО.

**Заголовки:**
- `Content-Type: application/json`
- `X-Gemini-Api-Key: <ключ>` *(необов'язковий; якщо не передано, використовується `GEMINI_API_KEY` із `.env` сервера; у режимі `AI_PROVIDER=mock` не потрібен)*
- `X-Request-Id: <ідентифікатор>` *(необов'язковий; повертається у заголовку відповіді та полі `request_id`)*

**Тіло запиту (`DiagnoseRequest`):**
- `car_model`: `string` (необов'язково, до `80` символів)
- `engine_type`: `"petrol" | "diesel" | "hybrid" | "electric"` (обов'язково)
- `mileage_km`: `integer` (`0..2_000_000`, обов'язково)
- `symptom`: `string` (`5..600` символів після нормалізації пробілів, обов'язково)
- `obd_code`: `string` (необов'язковий код OBD-II, формат `^[PCBU][0-9A-F]{4}$`, напр. `P0420`)
- `driving_condition`: `string` (необов'язкові умови появи, до `120` символів)

```json
{
  "car_model": "Mazda 3 2019",
  "engine_type": "petrol",
  "mileage_km": 85000,
  "symptom": "Скрип при гальмуванні на малій швидкості",
  "obd_code": "",
  "driving_condition": "Під час гальмування"
}
```

**Успішна відповідь (`200 OK`, `DiagnoseResponse`):**
- `result_status`: `"ready" | "insufficient_data"` (за замовчуванням `"ready"`)
- `urgency`: `"low" | "medium" | "high"`
- `summary`: `string`
- `possible_causes`: `list[string]` (`1..5` пунктів при `"ready"`, `[]` при `"insufficient_data"`)
- `checklist`: `list[string]` (`1..6` пунктів при `"ready"`, `[]` при `"insufficient_data"`)
- `clarifying_questions`: `list[string]` (`0..4` уточнювальних запитань при `"insufficient_data"`)
- `disclaimer`: `string`
- `processing_ms`: `integer` (`>= 0`)
- `request_id`: `string | null` (ідентифікатор запиту для трасування у логах)

## 3. Уніфіковані помилки (`ErrorResponse`)
Усі контрольовані та непередбачені збої повертаються у форматі (разом із заголовком `X-Request-Id`):
```json
{
  "error_code": "VALIDATION_ERROR",
  "message": "Опишіть симптом або питання детальніше (щонайменше 5 символів).",
  "request_id": "a1b2c3d4e5f6"
}
```
Коди статусу та `error_code`:
- `422` — `VALIDATION_ERROR` (невалідні вхідні поля)
- `429` — `AI_RATE_LIMIT` (перевищено ліміт запитів AI)
- `502` — `AI_AUTH_ERROR`, `AI_BAD_REQUEST`, `AI_MODEL_NOT_FOUND`, `AI_UNAVAILABLE`, `AI_PROVIDER_ERROR`, `AI_EMPTY_RESPONSE`, `AI_INVALID_FORMAT`, `AI_INCOMPLETE_RESPONSE`
- `503` — `AI_KEY_MISSING` (відсутній ключ і в заголовку, і в `.env`)
- `504` — `AI_TIMEOUT` (перевищено `REQUEST_TIMEOUT_SECONDS`)
- `500` — `INTERNAL_ERROR` (без розкриття stack trace)
