"""Централізоване перетворення доменних і системних помилок у HTTP-відповіді."""

from fastapi import FastAPI, HTTPException, Request
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse

from app.domain.errors import (
    AIAuthError,
    AIBadRequestError,
    AIInvalidResponseError,
    AIKeyMissingError,
    AIModelNotFoundError,
    AIProviderUnavailableError,
    AIRateLimitError,
    AITimeoutError,
    DomainError,
)
from app.schemas import ErrorResponse

_DOMAIN_ERROR_STATUS: dict[type[DomainError], int] = {
    AIKeyMissingError: 503,
    AIAuthError: 502,
    AIBadRequestError: 502,
    AIModelNotFoundError: 502,
    AIRateLimitError: 429,
    AITimeoutError: 504,
    AIProviderUnavailableError: 502,
    AIInvalidResponseError: 502,
}


def _extract_request_id(request: Request) -> str | None:
    request_id = getattr(request.state, "request_id", None)
    return str(request_id) if request_id else None


def _error_json_response(
    status_code: int,
    error_code: str,
    message: str,
    request_id: str | None,
) -> JSONResponse:
    headers = {"X-Request-Id": request_id} if request_id else None
    return JSONResponse(
        status_code=status_code,
        content=ErrorResponse(
            error_code=error_code,
            message=message,
            request_id=request_id,
        ).model_dump(),
        headers=headers,
    )


def register_error_handlers(app: FastAPI) -> None:
    """Реєструє єдині обробники доменних, валідаційних та непередбачених помилок."""

    @app.exception_handler(DomainError)
    async def domain_error_handler(request: Request, exc: DomainError) -> JSONResponse:
        status_code = _DOMAIN_ERROR_STATUS.get(type(exc), 500)
        return _error_json_response(
            status_code=status_code,
            error_code=exc.error_code,
            message=exc.message,
            request_id=_extract_request_id(request),
        )

    @app.exception_handler(RequestValidationError)
    async def validation_error_handler(
        request: Request,
        exc: RequestValidationError,
    ) -> JSONResponse:
        first_error = exc.errors()[0] if exc.errors() else {}
        field = ".".join(str(part) for part in first_error.get("loc", []) if part != "body")
        if field == "symptom":
            msg = "Опишіть симптом або питання детальніше (щонайменше 5 символів)."
        elif field == "mileage_km":
            msg = "Вкажіть коректний пробіг (ціле число від 0 до 2 000 000 км)."
        elif field == "engine_type":
            msg = "Оберіть підтримуваний тип двигуна: petrol, diesel, hybrid або electric."
        elif field == "obd_code":
            msg = "Код OBD-II має бути у форматі P0420, C0035, B0100 або U0100."
        else:
            msg = "Перевірте коректність заповнення обов'язкових полів запиту."

        return _error_json_response(
            status_code=422,
            error_code="VALIDATION_ERROR",
            message=msg,
            request_id=_extract_request_id(request),
        )

    @app.exception_handler(HTTPException)
    async def http_error_handler(request: Request, exc: HTTPException) -> JSONResponse:
        return _error_json_response(
            status_code=exc.status_code,
            error_code="HTTP_ERROR",
            message=str(exc.detail),
            request_id=_extract_request_id(request),
        )

    @app.exception_handler(Exception)
    async def unhandled_error_handler(request: Request, __: Exception) -> JSONResponse:
        return _error_json_response(
            status_code=500,
            error_code="INTERNAL_ERROR",
            message="Виникла внутрішня помилка сервера. Спробуйте ще раз пізніше.",
            request_id=_extract_request_id(request),
        )
