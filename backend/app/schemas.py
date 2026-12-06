"""Pydantic-схеми запитів, відповідей і помилок для AutoCare AI API."""

from typing import Literal
from pydantic import BaseModel, Field, field_validator

EngineType = Literal["petrol", "diesel", "hybrid", "electric"]
UrgencyLevel = Literal["low", "medium", "high"]


class HealthResponse(BaseModel):
    """Схема відповіді перевірки доступності сервісу."""

    status: Literal["ok"] = "ok"
    service: str = "autocare-ai-backend"
    version: str = "0.1.0"
    ai_configured: bool
    key_source: Literal["none", "env", "header", "mock"] = "none"
    model: str = "gemini-4-hydrogen"
    provider: str = "gemini"


class DiagnoseRequest(BaseModel):
    """Вхідні дані від мобільного клієнта для первинної діагностики авто."""

    car_model: str = Field(
        default="",
        max_length=80,
        description="Марка, модель або рік авто (необов'язково).",
    )
    engine_type: EngineType = Field(
        ...,
        description="Тип двигуна: petrol, diesel, hybrid або electric.",
    )
    mileage_km: int = Field(
        ...,
        ge=0,
        le=2_000_000,
        description="Поточний пробіг автомобіля у кілометрах.",
    )
    symptom: str = Field(
        ...,
        min_length=5,
        max_length=600,
        description="Опис симптому несправності або питання щодо ТО.",
    )

    @field_validator("car_model", mode="before")
    @classmethod
    def normalize_car_model(cls, value: object) -> str:
        if value is None:
            return ""
        return str(value).strip()

    @field_validator("symptom", mode="before")
    @classmethod
    def normalize_symptom(cls, value: object) -> str:
        if value is None:
            return ""
        return " ".join(str(value).strip().split())


class DiagnoseResponse(BaseModel):
    """Структурована відповідь AI-діагностики для мобільного інтерфейсу."""

    urgency: UrgencyLevel
    summary: str = Field(..., min_length=1)
    possible_causes: list[str] = Field(..., min_length=1, max_length=5)
    checklist: list[str] = Field(..., min_length=1, max_length=6)
    disclaimer: str = Field(..., min_length=1)
    processing_ms: int = Field(..., ge=0)
    request_id: str | None = None


class ErrorResponse(BaseModel):
    """Уніфікована модель контрольованої помилки без технічних деталей."""

    error_code: str
    message: str
    request_id: str | None = None
