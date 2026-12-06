"""HTTP-маршрути стану сервісу та первинної AI-діагностики."""

from fastapi import APIRouter, Depends, Header, Request

from app.api.dependencies import get_diagnosis_service
from app.domain.models import DiagnosisInput
from app.schemas import DiagnoseRequest, DiagnoseResponse, ErrorResponse, HealthResponse
from app.services.diagnosis_service import DiagnosisService

router = APIRouter()


@router.get("/health", response_model=HealthResponse, tags=["System"])
async def health_check(
    service: DiagnosisService = Depends(get_diagnosis_service),
    x_gemini_api_key: str | None = Header(default=None, alias="X-Gemini-Api-Key"),
) -> HealthResponse:
    """Перевіряє доступність сервісу та джерело активного AI-ключа без розкриття секретів."""
    health = service.get_health(override_api_key=x_gemini_api_key)
    return HealthResponse(
        ai_configured=health.ai_configured,
        key_source=health.key_source,
        model=health.model,
        provider=health.provider,
    )


@router.post(
    "/diagnose",
    response_model=DiagnoseResponse,
    responses={
        422: {"model": ErrorResponse},
        429: {"model": ErrorResponse},
        502: {"model": ErrorResponse},
        503: {"model": ErrorResponse},
        504: {"model": ErrorResponse},
    },
    tags=["Diagnostics"],
)
async def diagnose(
    request: Request,
    payload: DiagnoseRequest,
    service: DiagnosisService = Depends(get_diagnosis_service),
    x_gemini_api_key: str | None = Header(default=None, alias="X-Gemini-Api-Key"),
) -> DiagnoseResponse:
    """Виконує первинний AI-аналіз симптому чи запиту щодо обслуговування авто."""
    diagnosis_input = DiagnosisInput(
        car_model=payload.car_model,
        engine_type=payload.engine_type,
        mileage_km=payload.mileage_km,
        symptom=payload.symptom,
        obd_code=payload.obd_code,
        driving_condition=payload.driving_condition,
    )
    output = await service.diagnose(
        data=diagnosis_input,
        override_api_key=x_gemini_api_key,
    )
    request_id = getattr(request.state, "request_id", None)
    return DiagnoseResponse(
        urgency=output.urgency,
        summary=output.summary,
        possible_causes=output.possible_causes,
        checklist=output.checklist,
        disclaimer=output.disclaimer,
        processing_ms=output.processing_ms,
        request_id=str(request_id) if request_id else None,
        result_status=output.result_status,
        clarifying_questions=output.clarifying_questions,
    )
