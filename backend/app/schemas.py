"""Pydantic-схеми запитів, відповідей і помилок для AutoCare AI API."""

from typing import Literal
from pydantic import BaseModel, Field, field_validator, model_validator

from app.domain.rules import OBD_CODE_RE

EngineType = Literal["petrol", "diesel", "hybrid", "electric"]
UrgencyLevel = Literal["low", "medium", "high"]
ResultStatus = Literal["ready", "insufficient_data"]


class HealthResponse(BaseModel):
    """Схема відповіді перевірки доступності сервісу."""

    status: Literal["ok"] = "ok"
    service: str = "autocare-ai-backend"
    version: str = "0.2.0"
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
    obd_code: str = Field(
        default="",
        max_length=16,
        description="Опціональний код помилки OBD-II (наприклад, P0420).",
    )
    driving_condition: str = Field(
        default="",
        max_length=120,
        description="Опціональні умови появи симптому (наприклад, на холодну, на трасі).",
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

    @field_validator("obd_code", mode="before")
    @classmethod
    def normalize_obd_code(cls, value: object) -> str:
        if value is None:
            return ""
        cleaned = "".join(str(value).strip().upper().split())
        if cleaned and not OBD_CODE_RE.match(cleaned):
            raise ValueError("INVALID_OBD_CODE")
        return cleaned

    @field_validator("driving_condition", mode="before")
    @classmethod
    def normalize_driving_condition(cls, value: object) -> str:
        if value is None:
            return ""
        return " ".join(str(value).strip().split())


class DiagnoseResponse(BaseModel):
    """Структурована відповідь AI-діагностики або запиту на уточнення даних."""

    urgency: UrgencyLevel
    summary: str = Field(..., min_length=1)
    possible_causes: list[str] = Field(default_factory=list, max_length=5)
    checklist: list[str] = Field(default_factory=list, max_length=6)
    disclaimer: str = Field(..., min_length=1)
    processing_ms: int = Field(..., ge=0)
    request_id: str | None = None
    result_status: ResultStatus = "ready"
    clarifying_questions: list[str] = Field(default_factory=list, max_length=4)

    @model_validator(mode="after")
    def validate_status_payload(self) -> "DiagnoseResponse":
        if self.result_status == "ready":
            if not self.possible_causes or not self.checklist:
                raise ValueError("Ready response must include possible_causes and checklist.")
        elif self.result_status == "insufficient_data":
            if not self.clarifying_questions:
                raise ValueError("Insufficient data response must include clarifying_questions.")
        return self


class ErrorResponse(BaseModel):
    """Уніфікована модель контрольованої помилки без технічних деталей."""

    error_code: str
    message: str
    request_id: str | None = None
