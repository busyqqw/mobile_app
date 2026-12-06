"""Чисті доменні моделі бізнес-логіки (незалежні від Pydantic і HTTP)."""

from dataclasses import dataclass, field
from typing import Literal

EngineType = Literal["petrol", "diesel", "hybrid", "electric"]
UrgencyLevel = Literal["low", "medium", "high"]
KeySource = Literal["none", "env", "header", "mock"]
ResultStatus = Literal["ready", "insufficient_data"]


@dataclass(frozen=True)
class DiagnosisInput:
    """Вхідні дані автомобіля, умов прояву та коду OBD-II для доменного сервісу."""

    car_model: str
    engine_type: EngineType
    mileage_km: int
    symptom: str
    obd_code: str = ""
    driving_condition: str = ""


@dataclass(frozen=True)
class DiagnosisOutput:
    """Доменний результат первинної діагностики або запиту на уточнення даних."""

    urgency: UrgencyLevel
    summary: str
    possible_causes: list[str]
    checklist: list[str]
    disclaimer: str
    processing_ms: int
    result_status: ResultStatus = "ready"
    clarifying_questions: list[str] = field(default_factory=list)


@dataclass(frozen=True)
class HealthInfo:
    """Доменний стан готовності сервісу та активного AI-провайдера."""

    ai_configured: bool
    key_source: KeySource
    model: str
    provider: str
