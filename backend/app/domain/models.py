"""Чисті доменні моделі бізнес-логіки (незалежні від Pydantic і HTTP)."""

from dataclasses import dataclass
from typing import Literal

EngineType = Literal["petrol", "diesel", "hybrid", "electric"]
UrgencyLevel = Literal["low", "medium", "high"]
KeySource = Literal["none", "env", "header", "mock"]


@dataclass(frozen=True)
class DiagnosisInput:
    """Вхідні дані автомобіля та опису симптому для доменного сервісу."""

    car_model: str
    engine_type: EngineType
    mileage_km: int
    symptom: str


@dataclass(frozen=True)
class DiagnosisOutput:
    """Доменний результат первинної діагностики."""

    urgency: UrgencyLevel
    summary: str
    possible_causes: list[str]
    checklist: list[str]
    disclaimer: str
    processing_ms: int


@dataclass(frozen=True)
class HealthInfo:
    """Доменний стан готовності сервісу та активного AI-провайдера."""

    ai_configured: bool
    key_source: KeySource
    model: str
    provider: str
