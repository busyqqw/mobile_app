"""Сервіс взаємодії із зовнішнім AI API (Google Gemini) для первинної діагностики авто."""

import asyncio
import json
import logging
import time
from typing import Any

import httpx

from app.config import Settings
from app.schemas import DiagnoseRequest, DiagnoseResponse

logger = logging.getLogger("uvicorn.error")

_ENGINE_LABELS = {
    "petrol": "бензиновий",
    "diesel": "дизельний",
    "hybrid": "гібридний",
    "electric": "електричний",
}

_DEFAULT_DISCLAIMER = (
    "Попередня оцінка має інформаційний характер і не замінює професійну "
    "діагностику на СТО. При ознаках небезпеки припиніть рух."
)

_GEMINI_RESPONSE_SCHEMA: dict[str, Any] = {
    "type": "OBJECT",
    "properties": {
        "urgency": {
            "type": "STRING",
            "enum": ["low", "medium", "high"],
        },
        "summary": {"type": "STRING"},
        "possible_causes": {
            "type": "ARRAY",
            "items": {"type": "STRING"},
        },
        "checklist": {
            "type": "ARRAY",
            "items": {"type": "STRING"},
        },
    },
    "required": ["urgency", "summary", "possible_causes", "checklist"],
}


class AIServiceError(Exception):
    """Контрольована помилка AI-сервісу без розкриття внутрішніх деталей."""

    def __init__(self, status_code: int, error_code: str, message: str) -> None:
        super().__init__(message)
        self.status_code = status_code
        self.error_code = error_code
        self.message = message


def _build_prompt(request: DiagnoseRequest) -> str:
    car_label = request.car_model if request.car_model else "Не вказано"
    engine_label = _ENGINE_LABELS.get(request.engine_type, request.engine_type)
    return (
        "Ти — технічний автоконсультант. Проаналізуй звернення водія та дай "
        "коротку, практичну первинну оцінку українською мовою без вигаданих "
        "конкретних цін чи непідтверджених фактів.\n\n"
        f"Дані авто:\n"
        f"- Модель / рік: {car_label}\n"
        f"- Тип двигуна: {engine_label}\n"
        f"- Пробіг: {request.mileage_km} км\n"
        f"- Опис симптому або запит щодо ТО: {request.symptom}\n\n"
        "Поверни JSON за схемою:\n"
        "- urgency: 'low' (можна їхати, перевірити при нагоді), 'medium' "
        "(бажано найближчим часом звернутися на СТО) або 'high' "
        "(потенційно небезпечно, краще не продовжувати рух до перевірки).\n"
        "- summary: 1-2 зрозумілі речення з головним висновком.\n"
        "- possible_causes: від 2 до 4 найімовірніших причин простими словами.\n"
        "- checklist: від 2 до 4 безпечних базових кроків перевірки для водія."
    )


def _extract_candidate_text(payload: dict[str, Any]) -> str:
    candidates = payload.get("candidates")
    if not isinstance(candidates, list) or not candidates:
        raise AIServiceError(
            status_code=502,
            error_code="AI_EMPTY_RESPONSE",
            message="AI-сервіс повернув порожню відповідь. Спробуйте уточнити запит.",
        )

    parts = candidates[0].get("content", {}).get("parts", [])
    if not isinstance(parts, list) or not parts:
        raise AIServiceError(
            status_code=502,
            error_code="AI_EMPTY_RESPONSE",
            message="AI-сервіс не надав текстової відповіді. Спробуйте ще раз.",
        )

    text = parts[0].get("text")
    if not isinstance(text, str) or not text.strip():
        raise AIServiceError(
            status_code=502,
            error_code="AI_EMPTY_RESPONSE",
            message="Не вдалося отримати коректну відповідь від AI-сервісу.",
        )
    return text.strip()


def _parse_ai_json(raw_text: str, processing_ms: int) -> DiagnoseResponse:
    cleaned = raw_text.strip()
    if cleaned.startswith("```"):
        lines = cleaned.splitlines()
        cleaned = "\n".join(
            line for line in lines if not line.strip().startswith("```")
        ).strip()

    try:
        data = json.loads(cleaned)
    except json.JSONDecodeError as exc:
        raise AIServiceError(
            status_code=502,
            error_code="AI_INVALID_FORMAT",
            message="AI-сервіс повернув некоректний формат даних. Спробуйте повторити запит.",
        ) from exc

    if not isinstance(data, dict):
        raise AIServiceError(
            status_code=502,
            error_code="AI_INVALID_FORMAT",
            message="AI-сервіс повернув неочікувану структуру відповіді.",
        )

    urgency = data.get("urgency")
    if urgency not in ("low", "medium", "high"):
        urgency = "medium"

    summary = str(data.get("summary", "")).strip()
    causes = [str(item).strip() for item in data.get("possible_causes", []) if str(item).strip()][:5]
    checklist = [str(item).strip() for item in data.get("checklist", []) if str(item).strip()][:6]

    if not summary or not causes or not checklist:
        raise AIServiceError(
            status_code=502,
            error_code="AI_INCOMPLETE_RESPONSE",
            message="AI-сервіс повернув неповні рекомендації. Спробуйте ще раз.",
        )

    return DiagnoseResponse(
        urgency=urgency,
        summary=summary,
        possible_causes=causes,
        checklist=checklist,
        disclaimer=_DEFAULT_DISCLAIMER,
        processing_ms=processing_ms,
    )


def _generate_content_url(model_name: str) -> str:
    clean = model_name.strip().removeprefix("models/")
    return f"https://generativelanguage.googleapis.com/v1beta/models/{clean}:generateContent"


async def _discover_flash_model(
    client: httpx.AsyncClient,
    headers: dict[str, str],
    excluded_model: str,
) -> str | None:
    """Шукає активну Flash-модель у списку доступних моделей для поточного API-ключа."""
    try:
        resp = await client.get(
            "https://generativelanguage.googleapis.com/v1beta/models",
            headers={"x-goog-api-key": headers["x-goog-api-key"]},
        )
        if resp.status_code != 200:
            return None
        models = resp.json().get("models", [])
    except Exception:
        return None

    excluded_clean = excluded_model.strip().removeprefix("models/")
    candidates: list[str] = []
    for item in models:
        if not isinstance(item, dict):
            continue
        name = str(item.get("name", "")).removeprefix("models/").strip()
        methods = item.get("supportedGenerationMethods", [])
        if (
            name
            and name != excluded_clean
            and ("hydrogen" in name.lower() or "flash" in name.lower())
            and "tts" not in name.lower()
            and "image" not in name.lower()
            and isinstance(methods, list)
            and "generateContent" in methods
        ):
            candidates.append(name)

    if not candidates:
        return None

    # Надаємо пріоритет hydrogen / новим flash-версіям без preview/lite
    candidates.sort(
        key=lambda m: (
            "hydrogen" not in m.lower(),
            "preview" in m or "exp" in m,
            "lite" in m,
            m,
        )
    )
    return candidates[0]


def _build_request_body(request: DiagnoseRequest, model_name: str) -> dict[str, Any]:
    generation_config: dict[str, Any] = {
        "responseMimeType": "application/json",
        "responseSchema": _GEMINI_RESPONSE_SCHEMA,
    }
    lower_model = model_name.lower()
    if "gemini-3" in lower_model or "gemini-4" in lower_model:
        generation_config["thinkingConfig"] = {"thinkingLevel": "LOW"}
    elif "gemini-2.5" in lower_model:
        generation_config["temperature"] = 0.3
        generation_config["thinkingConfig"] = {"thinkingBudget": 0}
    else:
        generation_config["temperature"] = 0.3

    return {
        "contents": [{"parts": [{"text": _build_prompt(request)}]}],
        "generationConfig": generation_config,
    }


async def analyze_symptom(
    request: DiagnoseRequest,
    settings: Settings,
    override_api_key: str | None = None,
) -> DiagnoseResponse:
    """Надсилає структурований запит у Gemini API та повертає результат діагностики."""
    candidate_key = (override_api_key or "").strip()
    if not candidate_key and settings.has_configured_api_key():
        candidate_key = settings.gemini_api_key.strip()

    if not candidate_key or candidate_key == "your_gemini_api_key_here":
        raise AIServiceError(
            status_code=503,
            error_code="AI_KEY_MISSING",
            message=(
                "AI-сервіс не налаштований. Вкажіть ваш Gemini API ключ "
                "у налаштуваннях додатку або в .env на сервері."
            ),
        )

    model_name = settings.gemini_model.strip() or "gemini-4-hydrogen"
    headers = {
        "Content-Type": "application/json",
        "x-goog-api-key": candidate_key,
    }

    started = time.perf_counter()
    try:
        async with httpx.AsyncClient(timeout=settings.request_timeout_seconds) as client:
            response = await client.post(
                _generate_content_url(model_name),
                json=_build_request_body(request, model_name),
                headers=headers,
            )
            if response.status_code in (500, 502, 503):
                logger.warning(
                    "Gemini model '%s' returned HTTP %s; retrying once after brief pause.",
                    model_name,
                    response.status_code,
                )
                await asyncio.sleep(0.8)
                response = await client.post(
                    _generate_content_url(model_name),
                    json=_build_request_body(request, model_name),
                    headers=headers,
                )
            if response.status_code in (404, 500, 502, 503):
                logger.warning(
                    "Gemini model '%s' returned HTTP %s; trying fallback model discovery.",
                    model_name,
                    response.status_code,
                )
                fallback_model = await _discover_flash_model(client, headers, model_name)
                if fallback_model:
                    model_name = fallback_model
                    response = await client.post(
                        _generate_content_url(model_name),
                        json=_build_request_body(request, model_name),
                        headers=headers,
                    )
    except httpx.TimeoutException as exc:
        logger.warning(
            "Gemini API timed out after %.1fs (model=%s).",
            settings.request_timeout_seconds,
            model_name,
        )
        raise AIServiceError(
            status_code=504,
            error_code="AI_TIMEOUT",
            message="Перевищено час очікування відповіді від AI-сервісу. Спробуйте ще раз.",
        ) from exc
    except httpx.RequestError as exc:
        logger.warning("Gemini API connection error (model=%s).", model_name)
        raise AIServiceError(
            status_code=502,
            error_code="AI_UNAVAILABLE",
            message="Не вдалося з'єднатися із зовнішнім AI-сервісом. Перевірте інтернет на сервері.",
        ) from exc

    elapsed_ms = max(0, int((time.perf_counter() - started) * 1000))
    logger.info("Gemini API status=%s in %d ms (model=%s).", response.status_code, elapsed_ms, model_name)

    if response.status_code == 400:
        err_status = ""
        err_msg = ""
        try:
            err_obj = response.json().get("error", {})
            err_status = str(err_obj.get("status", ""))
            err_msg = str(err_obj.get("message", ""))
        except Exception:
            pass
        logger.warning(
            "Gemini API HTTP 400 status=%s (model=%s).",
            err_status or "UNKNOWN",
            model_name,
        )
        if "api key" in err_msg.lower() or "api_key" in err_msg.lower():
            raise AIServiceError(
                status_code=502,
                error_code="AI_AUTH_ERROR",
                message="Зовнішній AI-сервіс відхилив API-ключ. Перевірте правильність ключа.",
            )
        raise AIServiceError(
            status_code=502,
            error_code="AI_BAD_REQUEST",
            message="Некоректні параметри запиту до AI-сервісу.",
        )
    if response.status_code in (401, 403):
        logger.warning("Gemini API rejected request with HTTP %s (model=%s).", response.status_code, model_name)
        raise AIServiceError(
            status_code=502,
            error_code="AI_AUTH_ERROR",
            message="Зовнішній AI-сервіс відхилив API-ключ. Перевірте правильність ключа.",
        )
    if response.status_code == 404:
        logger.warning("Gemini model '%s' not found (HTTP 404).", model_name)
        raise AIServiceError(
            status_code=502,
            error_code="AI_MODEL_NOT_FOUND",
            message="Обрана AI-модель недоступна для вашого API-ключа.",
        )
    if response.status_code == 429:
        logger.warning("Gemini API rate limit HTTP 429 (model=%s).", model_name)
        raise AIServiceError(
            status_code=429,
            error_code="AI_RATE_LIMIT",
            message="Досягнуто ліміт запитів до AI-сервісу. Зачекайте трохи й повторіть спробу.",
        )
    if response.status_code >= 400:
        logger.warning("Gemini API returned HTTP %s (model=%s).", response.status_code, model_name)
        raise AIServiceError(
            status_code=502,
            error_code="AI_PROVIDER_ERROR",
            message="Зовнішній AI-сервіс тимчасово недоступний. Спробуйте пізніше.",
        )

    try:
        payload = response.json()
    except ValueError as exc:
        raise AIServiceError(
            status_code=502,
            error_code="AI_INVALID_FORMAT",
            message="AI-сервіс повернув пошкоджену відповідь.",
        ) from exc

    raw_text = _extract_candidate_text(payload)
    return _parse_ai_json(raw_text, processing_ms=elapsed_ms)
