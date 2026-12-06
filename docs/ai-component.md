# AI-компонент — AutoCare AI

## Призначення
AI-компонент побудований навколо доменного контракту `AIProvider` (`backend/app/domain/interfaces.py`) та двох взаємозамінних реалізацій (`backend/app/infrastructure/providers/gemini_provider.py` і `mock_provider.py`). Він перетворює короткі структуровані параметри автомобіля та опис симптому водія на стандартизовану технічну рекомендацію українською мовою.

## Провайдери, модель і параметри
- **Реальний провайдер (`GeminiAIProvider`):** Google Gemini REST API (`https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent`).
- **Автономний провайдер (`MockAIProvider`):** активується через `AI_PROVIDER=mock`, повертає детерміновані структуровані рекомендації без мережі та API-ключа.
- **Модель за замовчуванням:** `gemini-4-hydrogen` (задається у `Settings.gemini_model` / змінній `GEMINI_MODEL`).
- **Режим генерації (`generationConfig`):**
  - `responseMimeType`: `"application/json"`
  - `responseSchema`: сувора схема з полями `result_status` (`ready | insufficient_data`), `urgency` (`low | medium | high`), `summary`, `possible_causes`, `checklist`, `clarifying_questions`.
  - Для `gemini-3*` та `gemini-4*`: `thinkingConfig.thinkingLevel = "LOW"` для швидкої відповіді (3–12 с).
  - Для `gemini-2.5*`: `thinkingConfig.thinkingBudget = 0` та `temperature = 0.3`.
- **Доменні правила перевірки (`backend/app/domain/rules.py`):**
  - `assess_input_sufficiency()` відсіває розмиті та неавтомобільні запити без коду OBD-II до виклику моделі або повертає чесний статус `insufficient_data` із `clarifying_questions`, економлячи квоту й запобігаючи вигаданим діагнозам.
  - `OBD_CODE_RE` перевіряє коректність формату коду (`P`/`C`/`B`/`U` + 4 hex-символи).
- **Таймаут запиту:** `45.0` с (`REQUEST_TIMEOUT_SECONDS`).

## Логіка стійкості (Retry та Fallback)
1. При отриманні HTTP `500`, `502` або `503` сервіс виконує паузу `0.8` с і робить 1 повторний запит до тієї самої моделі.
2. Якщо після цього статус залишається `404`, `500`, `502` або `503`, викликається `_discover_flash_model`: сервер запитує `GET /v1beta/models`, фільтрує доступні моделі з `generateContent` (що містять `hydrogen` або `flash`, крім `tts`/`image`) і робить 1 резервний запит.
3. Текст відповіді очищається від можливих markdown-огорож (```` ``` ````) і перевіряється у `_parse_ai_json`.

## Обмеження
- AI дає лише попередню інформаційну оцінку, а не точний діагноз без огляду авто (дисклеймер завжди додається сервером).
- Необхідний активний `GEMINI_API_KEY` (в `.env` на сервері або в заголовку `X-Gemini-Api-Key`) та інтернет на сервері.
- На безкоштовному тарифі можливі затримки або ліміт `429`.
