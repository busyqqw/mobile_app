"""Автоматичні тести REST API та обробки помилок FastAPI-бекенду."""

import json
import httpx
from fastapi.testclient import TestClient

from app.api.dependencies import get_ai_provider
from app.core.config import Settings, get_settings
from app.domain.errors import AIRateLimitError
from app.infrastructure.providers.gemini_provider import GeminiAIProvider
from app.infrastructure.providers.mock_provider import MockAIProvider
from app.main import app


def _override_settings(api_key: str = "test-secret-key", ai_provider: str = "gemini") -> None:
    app.dependency_overrides[get_settings] = lambda: Settings(
        ai_provider=ai_provider,
        gemini_api_key=api_key,
        gemini_model="gemini-4-hydrogen",
        request_timeout_seconds=5.0,
    )


def test_health_endpoint_reports_status_without_secrets() -> None:
    _override_settings(api_key="")
    try:
        client = TestClient(app)
        response = client.get("/health")
        assert response.status_code == 200
        body = response.json()
        assert body["status"] == "ok"
        assert body["service"] == "autocare-ai-backend"
        assert body["ai_configured"] is False
        assert "gemini_api_key" not in body
    finally:
        app.dependency_overrides.clear()


def test_diagnose_validation_rejects_empty_symptom() -> None:
    _override_settings()
    try:
        client = TestClient(app)
        response = client.post(
            "/diagnose",
            json={
                "car_model": "VW Golf 2018",
                "engine_type": "petrol",
                "mileage_km": 95000,
                "symptom": "   ",
            },
        )
        assert response.status_code == 422
        body = response.json()
        assert body["error_code"] == "VALIDATION_ERROR"
        assert "симптом" in body["message"].lower()
    finally:
        app.dependency_overrides.clear()


def test_diagnose_validation_rejects_negative_mileage() -> None:
    _override_settings()
    try:
        client = TestClient(app)
        response = client.post(
            "/diagnose",
            json={
                "car_model": "Skoda Octavia",
                "engine_type": "diesel",
                "mileage_km": -100,
                "symptom": "Скрип при гальмуванні зранку",
            },
        )
        assert response.status_code == 422
        assert response.json()["error_code"] == "VALIDATION_ERROR"
    finally:
        app.dependency_overrides.clear()


def test_diagnose_returns_503_when_api_key_missing() -> None:
    _override_settings(api_key="")
    try:
        client = TestClient(app)
        response = client.post(
            "/diagnose",
            json={
                "car_model": "Toyota Corolla",
                "engine_type": "hybrid",
                "mileage_km": 60000,
                "symptom": "Вібрація на кермі після 100 км/год",
            },
        )
        assert response.status_code == 503
        body = response.json()
        assert body["error_code"] == "AI_KEY_MISSING"
    finally:
        app.dependency_overrides.clear()


def test_diagnose_success_with_header_key_and_mocked_gemini(monkeypatch) -> None:
    _override_settings(api_key="")

    captured_headers: dict[str, str] = {}

    class FakeResponse:
        status_code = 200

        def json(self):
            inner = {
                "urgency": "medium",
                "summary": "Ймовірно зношені гальмівні колодки або потрапив бруд між колодкою та диском.",
                "possible_causes": [
                    "Знос фрикційного шару передніх колодок",
                    "Корозія або забруднення гальмівного диска",
                ],
                "checklist": [
                    "Візуально оглянути товщину колодок через спиці диска",
                    "Перевірити рівень гальмівної рідини під капотом",
                ],
            }
            return {
                "candidates": [
                    {"content": {"parts": [{"text": json.dumps(inner, ensure_ascii=False)}]}}
                ]
            }

    class FakeAsyncClient:
        def __init__(self, *args, **kwargs):
            pass

        async def __aenter__(self):
            return self

        async def __aexit__(self, exc_type, exc, tb):
            return False

        async def post(self, url, json=None, headers=None):
            captured_headers.update(headers or {})
            return FakeResponse()

    monkeypatch.setattr(httpx, "AsyncClient", FakeAsyncClient)

    try:
        client = TestClient(app)
        response = client.post(
            "/diagnose",
            headers={"X-Gemini-Api-Key": "user-runtime-key"},
            json={
                "car_model": "Mazda 3 2019",
                "engine_type": "petrol",
                "mileage_km": 84000,
                "symptom": "Скрип під час гальмування на малій швидкості",
            },
        )
        assert response.status_code == 200
        body = response.json()
        assert body["urgency"] == "medium"
        assert len(body["possible_causes"]) == 2
        assert len(body["checklist"]) == 2
        assert "СТО" in body["disclaimer"]
        assert captured_headers.get("x-goog-api-key") == "user-runtime-key"
    finally:
        app.dependency_overrides.clear()


def test_diagnose_handles_upstream_auth_error_without_leaking_key(monkeypatch) -> None:
    _override_settings(api_key="super-secret-value-123")

    class FakeErrorResponse:
        status_code = 403

        def json(self):
            return {"error": {"message": "API key invalid: super-secret-value-123"}}

    class FakeAsyncClient:
        def __init__(self, *args, **kwargs):
            pass

        async def __aenter__(self):
            return self

        async def __aexit__(self, exc_type, exc, tb):
            return False

        async def post(self, url, json=None, headers=None):
            return FakeErrorResponse()

    monkeypatch.setattr(httpx, "AsyncClient", FakeAsyncClient)

    try:
        client = TestClient(app)
        response = client.post(
            "/diagnose",
            json={
                "car_model": "Renault Megane",
                "engine_type": "diesel",
                "mileage_km": 145000,
                "symptom": "Важкий запуск двигуна зранку при морозі",
            },
        )
        assert response.status_code == 502
        body = response.json()
        assert body["error_code"] == "AI_AUTH_ERROR"
        assert "super-secret-value-123" not in response.text
        assert "Traceback" not in response.text
    finally:
        app.dependency_overrides.clear()


def test_diagnose_retries_with_discovered_flash_model_on_404(monkeypatch) -> None:
    _override_settings(api_key="test-key")
    called_urls: list[str] = []

    class Fake404Response:
        status_code = 404

        def json(self):
            return {"error": {"message": "Model not found"}}

    class FakeModelsResponse:
        status_code = 200

        def json(self):
            return {
                "models": [
                    {
                        "name": "models/gemini-3.5-flash-lite",
                        "supportedGenerationMethods": ["generateContent"],
                    }
                ]
            }

    class FakeSuccessResponse:
        status_code = 200

        def json(self):
            inner = {
                "urgency": "low",
                "summary": "Планове ТО можна виконати у штатному режимі.",
                "possible_causes": ["Регламентна заміна оливи та фільтрів"],
                "checklist": ["Перевірити рівень мастила і стан фільтрів"],
            }
            return {
                "candidates": [
                    {"content": {"parts": [{"text": json.dumps(inner, ensure_ascii=False)}]}}
                ]
            }

    class FakeAsyncClient:
        def __init__(self, *args, **kwargs):
            pass

        async def __aenter__(self):
            return self

        async def __aexit__(self, exc_type, exc, tb):
            return False

        async def get(self, url, headers=None):
            called_urls.append(f"GET {url}")
            return FakeModelsResponse()

        async def post(self, url, json=None, headers=None):
            called_urls.append(f"POST {url}")
            if "gemini-4-hydrogen" in url:
                return Fake404Response()
            return FakeSuccessResponse()

    monkeypatch.setattr(httpx, "AsyncClient", FakeAsyncClient)

    try:
        client = TestClient(app)
        response = client.post(
            "/diagnose",
            json={
                "car_model": "Toyota Corolla",
                "engine_type": "hybrid",
                "mileage_km": 90000,
                "symptom": "Що перевірити під час планового ТО на 90 000 км",
            },
        )
        assert response.status_code == 200
        assert response.json()["urgency"] == "low"
        assert any("gemini-3.5-flash-lite" in u for u in called_urls)
    finally:
        app.dependency_overrides.clear()


def test_diagnose_retries_on_transient_503_and_succeeds(monkeypatch) -> None:
    _override_settings(api_key="test-key")
    attempts = 0

    class Fake503Response:
        status_code = 503

        def json(self):
            return {"error": {"message": "Model overloaded"}}

    class FakeSuccessResponse:
        status_code = 200

        def json(self):
            inner = {
                "urgency": "medium",
                "summary": "Потрібно перевірити стан гальмівних колодок на СТО.",
                "possible_causes": ["Зношені колодки"],
                "checklist": ["Оглянути диски та колодки"],
            }
            return {
                "candidates": [
                    {"content": {"parts": [{"text": json.dumps(inner, ensure_ascii=False)}]}}
                ]
            }

    class FakeAsyncClient:
        def __init__(self, *args, **kwargs):
            pass

        async def __aenter__(self):
            return self

        async def __aexit__(self, exc_type, exc, tb):
            return False

        async def post(self, url, json=None, headers=None):
            nonlocal attempts
            attempts += 1
            if attempts == 1:
                return Fake503Response()
            return FakeSuccessResponse()

    monkeypatch.setattr(httpx, "AsyncClient", FakeAsyncClient)

    try:
        client = TestClient(app)
        response = client.post(
            "/diagnose",
            json={
                "car_model": "VW Passat",
                "engine_type": "diesel",
                "mileage_km": 150000,
                "symptom": "Скрип гальм під час зупинки",
            },
        )
        assert response.status_code == 200
        assert response.json()["urgency"] == "medium"
        assert attempts == 2
    finally:
        app.dependency_overrides.clear()


def test_health_endpoint_detects_header_key_without_leaking_it() -> None:
    _override_settings(api_key="")
    try:
        client = TestClient(app)
        response = client.get("/health", headers={"X-Gemini-Api-Key": "runtime-secret-key"})
        assert response.status_code == 200
        body = response.json()
        assert body["status"] == "ok"
        assert body["ai_configured"] is True
        assert body["key_source"] == "header"
        assert body["model"] == "gemini-4-hydrogen"
        assert body["provider"] == "gemini"
        assert "runtime-secret-key" not in response.text
    finally:
        app.dependency_overrides.clear()


def test_health_endpoint_with_mock_provider_requires_no_api_key() -> None:
    _override_settings(api_key="", ai_provider="mock")
    try:
        client = TestClient(app)
        response = client.get("/health")
        assert response.status_code == 200
        assert response.headers.get("X-Request-Id")
        body = response.json()
        assert body["ai_configured"] is True
        assert body["key_source"] == "mock"
        assert body["provider"] == "mock"
        assert body["model"] == "mock-autocare-v1"
    finally:
        app.dependency_overrides.clear()


def test_diagnose_with_mock_provider_and_propagates_request_id() -> None:
    _override_settings(api_key="", ai_provider="mock")
    try:
        client = TestClient(app)
        response = client.post(
            "/diagnose",
            headers={"X-Request-Id": "client-req-42"},
            json={
                "car_model": "Mazda 3 2019",
                "engine_type": "petrol",
                "mileage_km": 85000,
                "symptom": "Скрип при гальмуванні на малій швидкості",
            },
        )
        assert response.status_code == 200
        assert response.headers.get("X-Request-Id") == "client-req-42"
        body = response.json()
        assert body["request_id"] == "client-req-42"
        assert body["urgency"] == "medium"
        assert len(body["possible_causes"]) >= 1
        assert len(body["checklist"]) >= 1
    finally:
        app.dependency_overrides.clear()


def test_error_response_includes_generated_request_id_and_mapped_status() -> None:
    app.dependency_overrides[get_ai_provider] = lambda: MockAIProvider(
        simulated_error=AIRateLimitError("Перевищено квоту зовнішнього AI."),
    )
    try:
        client = TestClient(app)
        response = client.post(
            "/diagnose",
            json={
                "car_model": "Renault Megane",
                "engine_type": "diesel",
                "mileage_km": 140000,
                "symptom": "Втрата тяги після прогріву двигуна",
            },
        )
        assert response.status_code == 429
        header_req_id = response.headers.get("X-Request-Id")
        body = response.json()
        assert header_req_id
        assert body["error_code"] == "AI_RATE_LIMIT"
        assert body["request_id"] == header_req_id
    finally:
        app.dependency_overrides.clear()


def test_get_ai_provider_selects_mock_or_gemini() -> None:
    mock_provider = get_ai_provider(Settings(ai_provider="mock", gemini_api_key=""))
    gemini_provider = get_ai_provider(Settings(ai_provider="gemini", gemini_api_key=""))

    assert isinstance(mock_provider, MockAIProvider)
    assert isinstance(gemini_provider, GeminiAIProvider)


def test_diagnose_validation_rejects_invalid_obd_code() -> None:
    _override_settings(api_key="", ai_provider="mock")
    try:
        client = TestClient(app)
        response = client.post(
            "/diagnose",
            json={
                "car_model": "Skoda Octavia 2017",
                "engine_type": "diesel",
                "mileage_km": 160000,
                "symptom": "Горить Check Engine після заправки",
                "obd_code": "XYZ99",
            },
        )
        assert response.status_code == 422
        body = response.json()
        assert body["error_code"] == "VALIDATION_ERROR"
        assert "obd-ii" in body["message"].lower()
    finally:
        app.dependency_overrides.clear()


def test_diagnose_with_obd_code_and_driving_condition_in_mock_mode() -> None:
    _override_settings(api_key="", ai_provider="mock")
    try:
        client = TestClient(app)
        response = client.post(
            "/diagnose",
            json={
                "car_model": "Skoda Octavia 2017",
                "engine_type": "petrol",
                "mileage_km": 160000,
                "symptom": "Загорівся індикатор Check Engine",
                "obd_code": "p0420",
                "driving_condition": "Після заправки",
            },
        )
        assert response.status_code == 200
        body = response.json()
        assert body["result_status"] == "ready"
        assert "P0420" in body["summary"]
        assert "Після заправки" in body["summary"]
        assert body["clarifying_questions"] == []
    finally:
        app.dependency_overrides.clear()


def test_diagnose_returns_insufficient_data_for_vague_input() -> None:
    _override_settings(api_key="", ai_provider="mock")
    try:
        client = TestClient(app)
        response = client.post(
            "/diagnose",
            json={
                "car_model": "VW Golf 2018",
                "engine_type": "petrol",
                "mileage_km": 90000,
                "symptom": "Щось не так з авто",
            },
        )
        assert response.status_code == 200
        body = response.json()
        assert body["result_status"] == "insufficient_data"
        assert body["possible_causes"] == []
        assert body["checklist"] == []
        assert len(body["clarifying_questions"]) >= 2
    finally:
        app.dependency_overrides.clear()


def test_gemini_provider_handles_upstream_insufficient_data_response(monkeypatch) -> None:
    _override_settings(api_key="test-key", ai_provider="gemini")

    class FakeResponse:
        status_code = 200

        def json(self):
            content = {
                "result_status": "insufficient_data",
                "urgency": "low",
                "summary": "Опис занадто загальний, уточніть деталі.",
                "possible_causes": [],
                "checklist": [],
                "clarifying_questions": ["Який саме вузол турбує?"],
            }
            return {
                "candidates": [
                    {
                        "content": {
                            "parts": [{"text": json.dumps(content, ensure_ascii=False)}]
                        }
                    }
                ]
            }

    class FakeAsyncClient:
        def __init__(self, *args, **kwargs):
            pass

        async def __aenter__(self):
            return self

        async def __aexit__(self, exc_type, exc, tb):
            return False

        async def post(self, url, json=None, headers=None):
            return FakeResponse()

    monkeypatch.setattr(httpx, "AsyncClient", FakeAsyncClient)

    try:
        client = TestClient(app)
        response = client.post(
            "/diagnose",
            json={
                "car_model": "Renault Megane",
                "engine_type": "diesel",
                "mileage_km": 150000,
                "symptom": "Чути дивний звук під час руху містом",
            },
        )
        assert response.status_code == 200
        body = response.json()
        assert body["result_status"] == "insufficient_data"
        assert body["clarifying_questions"] == ["Який саме вузол турбує?"]
    finally:
        app.dependency_overrides.clear()
