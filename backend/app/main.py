"""Точка входу FastAPI-бекенду AutoCare AI."""

from fastapi import Depends, FastAPI, Header, HTTPException, Request
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse

from app.config import Settings, get_settings
from app.schemas import DiagnoseRequest, DiagnoseResponse, ErrorResponse, HealthResponse
from app.services.ai_service import AIServiceError, analyze_symptom

app = FastAPI(
    title="AutoCare AI Backend",
    description="REST API для первинної діагностики несправностей та обслуговування авто.",
    version="0.1.0",
)


@app.exception_handler(AIServiceError)
async def ai_service_error_handler(_: Request, exc: AIServiceError) -> JSONResponse:
    """Повертає контрольовану JSON-помилку AI-провайдера без секретів і stack trace."""
    return JSONResponse(
        status_code=exc.status_code,
        content=ErrorResponse(error_code=exc.error_code, message=exc.message).model_dump(),
    )


@app.exception_handler(RequestValidationError)
async def validation_error_handler(_: Request, exc: RequestValidationError) -> JSONResponse:
    """Повертає зрозуміле повідомлення при невалідних вхідних полях."""
    first_error = exc.errors()[0] if exc.errors() else {}
    field = ".".join(str(part) for part in first_error.get("loc", []) if part != "body")
    if field == "symptom":
        msg = "Опишіть симптом або питання детальніше (щонайменше 5 символів)."
    elif field == "mileage_km":
        msg = "Вкажіть коректний пробіг (ціле число від 0 до 2 000 000 км)."
    elif field == "engine_type":
        msg = "Оберіть підтримуваний тип двигуна: petrol, diesel, hybrid або electric."
    else:
        msg = "Перевірте коректність заповнення обов'язкових полів запиту."

    return JSONResponse(
        status_code=422,
        content=ErrorResponse(error_code="VALIDATION_ERROR", message=msg).model_dump(),
    )


@app.exception_handler(HTTPException)
async def http_error_handler(_: Request, exc: HTTPException) -> JSONResponse:
    """Уніфікує HTTP-помилки до формату ErrorResponse."""
    return JSONResponse(
        status_code=exc.status_code,
        content=ErrorResponse(error_code="HTTP_ERROR", message=str(exc.detail)).model_dump(),
    )


@app.exception_handler(Exception)
async def unhandled_error_handler(_: Request, __: Exception) -> JSONResponse:
    """Блокує витік внутрішніх stack trace користувачу при непередбачених збоях."""
    return JSONResponse(
        status_code=500,
        content=ErrorResponse(
            error_code="INTERNAL_ERROR",
            message="Виникла внутрішня помилка сервера. Спробуйте ще раз пізніше.",
        ).model_dump(),
    )


@app.get("/health", response_model=HealthResponse, tags=["System"])
async def health_check(
    settings: Settings = Depends(get_settings),
    x_gemini_api_key: str | None = Header(default=None, alias="X-Gemini-Api-Key"),
) -> HealthResponse:
    """Перевіряє доступність сервісу та джерело активного AI-ключа без розкриття секретів."""
    header_key = (x_gemini_api_key or "").strip()
    if header_key and header_key != "your_gemini_api_key_here":
        ai_configured = True
        key_source = "header"
    elif settings.has_configured_api_key():
        ai_configured = True
        key_source = "env"
    else:
        ai_configured = False
        key_source = "none"

    active_model = settings.gemini_model.strip() or "gemini-4-hydrogen"
    return HealthResponse(
        ai_configured=ai_configured,
        key_source=key_source,
        model=active_model,
    )


@app.post(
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
    payload: DiagnoseRequest,
    settings: Settings = Depends(get_settings),
    x_gemini_api_key: str | None = Header(default=None, alias="X-Gemini-Api-Key"),
) -> DiagnoseResponse:
    """Виконує первинний AI-аналіз симптому чи запиту щодо обслуговування авто."""
    return await analyze_symptom(
        request=payload,
        settings=settings,
        override_api_key=x_gemini_api_key,
    )
