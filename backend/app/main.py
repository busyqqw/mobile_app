"""Точка входу FastAPI-бекенду AutoCare AI (Composition Root)."""

import logging
import re
import time
from uuid import uuid4

from fastapi import FastAPI, Request

from app.api.error_handlers import register_error_handlers
from app.api.routes.diagnostics import router as diagnostics_router

logger = logging.getLogger("uvicorn.error")
_VALID_REQUEST_ID_RE = re.compile(r"^[A-Za-z0-9_-]{1,36}$")


def _resolve_request_id(raw_header: str | None) -> str:
    candidate = (raw_header or "").strip()
    if candidate and _VALID_REQUEST_ID_RE.match(candidate):
        return candidate
    return uuid4().hex[:12]


def create_app() -> FastAPI:
    """Збирає екземпляр FastAPI з middleware трасування, обробниками помилок і маршрутами."""
    app = FastAPI(
        title="AutoCare AI Backend",
        description="REST API для первинної діагностики несправностей та обслуговування авто.",
        version="0.2.0",
    )

    @app.middleware("http")
    async def request_id_middleware(request: Request, call_next):
        request_id = _resolve_request_id(request.headers.get("X-Request-Id"))
        request.state.request_id = request_id
        started = time.perf_counter()

        response = await call_next(request)
        elapsed_ms = int((time.perf_counter() - started) * 1000)
        response.headers["X-Request-Id"] = request_id

        logger.info(
            "request_id=%s method=%s path=%s status=%s duration_ms=%s",
            request_id,
            request.method,
            request.url.path,
            response.status_code,
            elapsed_ms,
        )
        return response

    register_error_handlers(app)
    app.include_router(diagnostics_router)
    return app


app = create_app()
