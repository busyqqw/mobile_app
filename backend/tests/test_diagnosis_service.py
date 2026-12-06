"""Модульні тести Application-сервісу DiagnosisService без викликів реального AI."""

import asyncio
import pytest

from app.domain.errors import AITimeoutError
from app.domain.models import DiagnosisInput, DiagnosisOutput, KeySource
from app.infrastructure.providers.mock_provider import MockAIProvider
from app.services.diagnosis_service import DiagnosisService


def test_service_get_health_returns_mock_provider_metadata() -> None:
    service = DiagnosisService(provider=MockAIProvider())
    health = service.get_health()

    assert health.ai_configured is True
    assert health.key_source == "mock"
    assert health.provider == "mock"
    assert health.model == "mock-autocare-v1"


def test_service_diagnose_high_urgency_for_critical_symptom() -> None:
    service = DiagnosisService(provider=MockAIProvider())
    payload = DiagnosisInput(
        car_model="Ford Focus 2016",
        engine_type="petrol",
        mileage_km=125000,
        symptom="Загорілася лампа тиску оливи та росте температура",
    )

    result = asyncio.run(service.diagnose(payload))

    assert result.urgency == "high"
    assert len(result.possible_causes) >= 3
    assert len(result.checklist) >= 3


def test_service_diagnose_medium_urgency_for_brake_symptom() -> None:
    service = DiagnosisService(provider=MockAIProvider())
    payload = DiagnosisInput(
        car_model="Mazda 3 2019",
        engine_type="petrol",
        mileage_km=85000,
        symptom="Скрип при гальмуванні на малій швидкості",
    )

    result = asyncio.run(service.diagnose(payload))

    assert result.urgency == "medium"
    assert "гальм" in result.summary.lower() or "сто" in result.summary.lower()


def test_service_diagnose_low_urgency_for_routine_maintenance() -> None:
    service = DiagnosisService(provider=MockAIProvider())
    payload = DiagnosisInput(
        car_model="Hyundai Tucson",
        engine_type="hybrid",
        mileage_km=45000,
        symptom="Регламентне обслуговування та перевірка батареї",
    )

    result = asyncio.run(service.diagnose(payload))

    assert result.urgency == "low"
    assert result.processing_ms >= 0


def test_service_propagates_domain_error_from_provider() -> None:
    service = DiagnosisService(
        provider=MockAIProvider(simulated_error=AITimeoutError("Перевищено час очікування.")),
    )
    payload = DiagnosisInput(
        car_model="VW Golf",
        engine_type="petrol",
        mileage_km=98000,
        symptom="Сторонній шум під капотом",
    )

    with pytest.raises(AITimeoutError, match="час очікування"):
        asyncio.run(service.diagnose(payload))


def test_service_accepts_custom_ai_provider_protocol_implementation() -> None:
    class StubProvider:
        def provider_name(self) -> str:
            return "stub"

        def active_model(self) -> str:
            return "stub-v1"

        def resolve_key_status(self, override_api_key: str | None = None) -> tuple[bool, KeySource]:
            return (bool(override_api_key), "header" if override_api_key else "none")

        async def generate_diagnosis(
            self,
            data: DiagnosisInput,
            override_api_key: str | None = None,
        ) -> DiagnosisOutput:
            return DiagnosisOutput(
                urgency="low",
                summary=f"Оброблено для {data.car_model}",
                possible_causes=["Тестова причина"],
                checklist=["Тестовий крок"],
                disclaimer="Тестове застереження",
                processing_ms=5,
            )

    service = DiagnosisService(provider=StubProvider())
    health = service.get_health(override_api_key="demo-key")
    output = asyncio.run(
        service.diagnose(
            DiagnosisInput(
                car_model="Toyota Yaris",
                engine_type="hybrid",
                mileage_km=32000,
                symptom="Перевірка стану батареї",
            )
        )
    )

    assert health.provider == "stub"
    assert health.key_source == "header"
    assert output.summary == "Оброблено для Toyota Yaris"
    assert output.processing_ms == 5


def test_service_diagnose_obd_p0300_returns_high_urgency() -> None:
    service = DiagnosisService(provider=MockAIProvider())
    payload = DiagnosisInput(
        car_model="Ford Focus 2016",
        engine_type="petrol",
        mileage_km=125000,
        symptom="Троїть двигун під навантаженням",
        obd_code="P0300",
        driving_condition="На холодну",
    )

    result = asyncio.run(service.diagnose(payload))

    assert result.result_status == "ready"
    assert result.urgency == "high"
    assert "P0300" in result.summary
    assert "На холодну" in result.summary


def test_service_diagnose_vague_input_returns_insufficient_data() -> None:
    service = DiagnosisService(provider=MockAIProvider())
    payload = DiagnosisInput(
        car_model="VW Golf 2018",
        engine_type="petrol",
        mileage_km=90000,
        symptom="Щось не так з авто",
    )

    result = asyncio.run(service.diagnose(payload))

    assert result.result_status == "insufficient_data"
    assert result.possible_causes == []
    assert len(result.clarifying_questions) >= 2
