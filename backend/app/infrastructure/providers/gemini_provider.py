"""Реальний адаптер Google Gemini API, що реалізує контракт AIProvider."""

import asyncio
import json
import logging
import time
from typing import Any

import httpx

from app.core.config import Settings
from app.domain.errors import (
    AIAuthError,
    AIBadRequestError,
    AIInvalidResponseError,
    AIKeyMissingError,
    AIModelNotFoundError,
    AIProviderUnavailableError,
    AIRateLimitError,
    AITimeoutError,
)
from app.domain.models import DiagnosisInput, DiagnosisOutput, KeySource, ResultStatus
from app.domain.rules import assess_input_sufficiency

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
        "result_status": {
            "type": "STRING",
            "enum": ["ready", "insufficient_data"],
        },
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
        "clarifying_questions": {
            "type": "ARRAY",
            "items": {"type": "STRING"},
        },
    },
    "required": ["result_status", "urgency", "summary", "possible_causes", "checklist"],
}


class GeminiAIProvider:
    """Адаптер до Google Gemini REST API із підтримкою retry та model discovery."""

    def __init__(self, settings: Settings) -> None:
        self._settings = settings

    def provider_name(self) -> str:
        return "gemini"

    def active_model(self) -> str:
        return self._settings.gemini_model.strip() or "gemini-4-hydrogen"

    def resolve_key_status(self, override_api_key: str | None = None) -> tuple[bool, KeySource]:
        header_key = (override_api_key or "").strip()
        if header_key and header_key != "your_gemini_api_key_here":
            return True, "header"
        if self._settings.has_configured_api_key():
            return True, "env"
        return False, "none"

    async def generate_diagnosis(
        self,
        data: DiagnosisInput,
        override_api_key: str | None = None,
    ) -> DiagnosisOutput:
        candidate_key = (override_api_key or "").strip()
        if not candidate_key and self._settings.has_configured_api_key():
            candidate_key = self._settings.gemini_api_key.strip()

        if not candidate_key or candidate_key == "your_gemini_api_key_here":
            raise AIKeyMissingError(
                "AI-сервіс не налаштований. Вкажіть ваш Gemini API ключ "
                "у налаштуваннях додатку або в .env на сервері."
            )

        is_sufficient, insuff_summary, questions = assess_input_sufficiency(data)
        if not is_sufficient:
            return DiagnosisOutput(
                urgency="low",
                summary=insuff_summary,
                possible_causes=[],
                checklist=[],
                disclaimer=_DEFAULT_DISCLAIMER,
                processing_ms=5,
                result_status="insufficient_data",
                clarifying_questions=questions,
            )

        model_name = self.active_model()
        headers = {
            "Content-Type": "application/json",
            "x-goog-api-key": candidate_key,
        }

        started = time.perf_counter()
        try:
            async with httpx.AsyncClient(timeout=self._settings.request_timeout_seconds) as client:
                response = await client.post(
                    self._generate_content_url(model_name),
                    json=self._build_request_body(data, model_name),
                    headers=headers,
                )
                if response.status_code in (500, 502, 503):
                    logger.warning(
                        "Gemini model '%s' returned HTTP %s; retrying once.",
                        model_name,
                        response.status_code,
                    )
                    await asyncio.sleep(0.8)
                    response = await client.post(
                        self._generate_content_url(model_name),
                        json=self._build_request_body(data, model_name),
                        headers=headers,
                    )
                if response.status_code in (404, 500, 502, 503):
                    logger.warning(
                        "Gemini model '%s' returned HTTP %s; trying model discovery.",
                        model_name,
                        response.status_code,
                    )
                    fallback_model = await self._discover_flash_model(client, headers, model_name)
                    if fallback_model:
                        model_name = fallback_model
                        response = await client.post(
                            self._generate_content_url(model_name),
                            json=self._build_request_body(data, model_name),
                            headers=headers,
                        )
        except httpx.TimeoutException as exc:
            logger.warning(
                "Gemini API timed out after %.1fs (model=%s).",
                self._settings.request_timeout_seconds,
                model_name,
            )
            raise AITimeoutError(
                "Перевищено час очікування відповіді від AI-сервісу. Спробуйте ще раз."
            ) from exc
        except httpx.RequestError as exc:
            logger.warning("Gemini API connection error (model=%s).", model_name)
            raise AIProviderUnavailableError(
                "Не вдалося з'єднатися із зовнішнім AI-сервісом. Перевірте інтернет на сервері."
            ) from exc

        elapsed_ms = max(0, int((time.perf_counter() - started) * 1000))
        logger.info("Gemini API status=%s in %d ms (model=%s).", response.status_code, elapsed_ms, model_name)

        self._raise_for_upstream_status(response, model_name)

        try:
            payload = response.json()
        except ValueError as exc:
            raise AIInvalidResponseError("AI-сервіс повернув пошкоджену відповідь.") from exc

        raw_text = self._extract_candidate_text(payload)
        return self._parse_ai_json(raw_text, processing_ms=elapsed_ms)

    def _raise_for_upstream_status(self, response: httpx.Response, model_name: str) -> None:
        if response.status_code == 400:
            err_status = ""
            err_msg = ""
            try:
                err_obj = response.json().get("error", {})
                err_status = str(err_obj.get("status", ""))
                err_msg = str(err_obj.get("message", ""))
            except Exception:
                pass
            logger.warning("Gemini API HTTP 400 status=%s (model=%s).", err_status or "UNKNOWN", model_name)
            if "api key" in err_msg.lower() or "api_key" in err_msg.lower():
                raise AIAuthError("Зовнішній AI-сервіс відхилив API-ключ. Перевірте правильність ключа.")
            raise AIBadRequestError("Некоректні параметри запиту до AI-сервісу.")

        if response.status_code in (401, 403):
            logger.warning("Gemini API rejected request with HTTP %s (model=%s).", response.status_code, model_name)
            raise AIAuthError("Зовнішній AI-сервіс відхилив API-ключ. Перевірте правильність ключа.")

        if response.status_code == 404:
            logger.warning("Gemini model '%s' not found (HTTP 404).", model_name)
            raise AIModelNotFoundError("Обрана AI-модель недоступна для вашого API-ключа.")

        if response.status_code == 429:
            logger.warning("Gemini API rate limit HTTP 429 (model=%s).", model_name)
            raise AIRateLimitError(
                "Досягнуто ліміт запитів до AI-сервісу. Зачекайте трохи й повторіть спробу."
            )

        if response.status_code >= 400:
            logger.warning("Gemini API returned HTTP %s (model=%s).", response.status_code, model_name)
            raise AIProviderUnavailableError("Зовнішній AI-сервіс тимчасово недоступний. Спробуйте пізніше.")

    @staticmethod
    def _generate_content_url(model_name: str) -> str:
        clean = model_name.strip().removeprefix("models/")
        return f"https://generativelanguage.googleapis.com/v1beta/models/{clean}:generateContent"

    @staticmethod
    def _build_prompt(data: DiagnosisInput) -> str:
        car_label = data.car_model if data.car_model else "Не вказано"
        engine_label = _ENGINE_LABELS.get(data.engine_type, data.engine_type)
        obd_label = data.obd_code if data.obd_code else "Не вказано"
        condition_label = data.driving_condition if data.driving_condition else "Не вказано"
        return (
            "Ти — технічний автоконсультант. Проаналізуй звернення водія та дай "
            "коротку, практичну первинну оцінку українською мовою без вигаданих "
            "конкретних цін чи непідтверджених фактів.\n\n"
            f"Дані авто:\n"
            f"- Модель / рік: {car_label}\n"
            f"- Тип двигуна: {engine_label}\n"
            f"- Пробіг: {data.mileage_km} км\n"
            f"- Код OBD-II: {obd_label}\n"
            f"- Умови появи симптому: {condition_label}\n"
            f"- Опис симптому або запит щодо ТО: {data.symptom}\n\n"
            "Правило якості даних:\n"
            "Якщо запит не стосується автомобіля або занадто загальний і без коду OBD-II неможливо "
            "зробити обґрунтоване припущення, поверни result_status='insufficient_data', чесне "
            "пояснення у summary, порожні списки possible_causes і checklist та 2-3 уточнювальні "
            "питання у clarifying_questions.\n\n"
            "Інакше поверни result_status='ready' та заповни:\n"
            "- urgency: 'low' (можна їхати, перевірити при нагоді), 'medium' "
            "(бажано найближчим часом звернутися на СТО) або 'high' "
            "(потенційно небезпечно, краще не продовжувати рух до перевірки).\n"
            "- summary: 1-2 зрозумілі речення з головним висновком з урахуванням коду OBD-II та умов.\n"
            "- possible_causes: від 2 до 4 найімовірніших причин простими словами.\n"
            "- checklist: від 2 до 4 безпечних базових кроків перевірки для водія.\n"
            "- clarifying_questions: порожній масив []."
        )

    def _build_request_body(self, data: DiagnosisInput, model_name: str) -> dict[str, Any]:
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
            "contents": [{"parts": [{"text": self._build_prompt(data)}]}],
            "generationConfig": generation_config,
        }

    @staticmethod
    async def _discover_flash_model(
        client: httpx.AsyncClient,
        headers: dict[str, str],
        excluded_model: str,
    ) -> str | None:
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

        candidates.sort(
            key=lambda m: (
                "hydrogen" not in m.lower(),
                "preview" in m or "exp" in m,
                "lite" in m,
                m,
            )
        )
        return candidates[0]

    @staticmethod
    def _extract_candidate_text(payload: dict[str, Any]) -> str:
        candidates = payload.get("candidates")
        if not isinstance(candidates, list) or not candidates:
            raise AIInvalidResponseError(
                "AI-сервіс повернув порожню відповідь. Спробуйте уточнити запит.",
                error_code="AI_EMPTY_RESPONSE",
            )

        parts = candidates[0].get("content", {}).get("parts", [])
        if not isinstance(parts, list) or not parts:
            raise AIInvalidResponseError(
                "AI-сервіс не надав текстової відповіді. Спробуйте ще раз.",
                error_code="AI_EMPTY_RESPONSE",
            )

        text = parts[0].get("text")
        if not isinstance(text, str) or not text.strip():
            raise AIInvalidResponseError(
                "Не вдалося отримати коректну відповідь від AI-сервісу.",
                error_code="AI_EMPTY_RESPONSE",
            )
        return text.strip()

    @staticmethod
    def _parse_ai_json(raw_text: str, processing_ms: int) -> DiagnosisOutput:
        cleaned = raw_text.strip()
        if cleaned.startswith("```"):
            lines = cleaned.splitlines()
            cleaned = "\n".join(line for line in lines if not line.strip().startswith("```")).strip()

        try:
            parsed = json.loads(cleaned)
        except json.JSONDecodeError as exc:
            raise AIInvalidResponseError(
                "AI-сервіс повернув некоректний формат даних. Спробуйте повторити запит."
            ) from exc

        if not isinstance(parsed, dict):
            raise AIInvalidResponseError("AI-сервіс повернув неочікувану структуру відповіді.")

        raw_status = parsed.get("result_status", "ready")
        result_status: ResultStatus = (
            "insufficient_data" if raw_status == "insufficient_data" else "ready"
        )

        urgency = parsed.get("urgency")
        if urgency not in ("low", "medium", "high"):
            urgency = "low" if result_status == "insufficient_data" else "medium"

        summary = str(parsed.get("summary", "")).strip()
        causes = [str(item).strip() for item in parsed.get("possible_causes", []) if str(item).strip()][:5]
        checklist = [str(item).strip() for item in parsed.get("checklist", []) if str(item).strip()][:6]
        questions = [
            str(item).strip() for item in parsed.get("clarifying_questions", []) if str(item).strip()
        ][:4]

        if result_status == "insufficient_data":
            if not summary:
                summary = "Недостатньо даних для надійної діагностики. Уточніть деталі симптому."
            if not questions:
                questions = [
                    "Опишіть, де саме виникає проблема та за яких умов руху.",
                    "Чи світяться індикатори помилок і чи є код OBD-II?",
                ]
            return DiagnosisOutput(
                urgency="low",
                summary=summary,
                possible_causes=[],
                checklist=[],
                disclaimer=_DEFAULT_DISCLAIMER,
                processing_ms=processing_ms,
                result_status="insufficient_data",
                clarifying_questions=questions,
            )

        if not summary or not causes or not checklist:
            raise AIInvalidResponseError(
                "AI-сервіс повернув неповні рекомендації. Спробуйте ще раз.",
                error_code="AI_INCOMPLETE_RESPONSE",
            )

        return DiagnosisOutput(
            urgency=urgency,
            summary=summary,
            possible_causes=causes,
            checklist=checklist,
            disclaimer=_DEFAULT_DISCLAIMER,
            processing_ms=processing_ms,
            result_status="ready",
            clarifying_questions=[],
        )
