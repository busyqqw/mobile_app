"""Dependency Injection для FastAPI-маршрутів AutoCare AI."""

from fastapi import Depends

from app.core.config import Settings, get_settings
from app.domain.interfaces import AIProvider
from app.infrastructure.providers.gemini_provider import GeminiAIProvider
from app.infrastructure.providers.mock_provider import MockAIProvider
from app.services.diagnosis_service import DiagnosisService


def get_ai_provider(settings: Settings = Depends(get_settings)) -> AIProvider:
    """Повертає активного AI-провайдера відповідно до налаштування AI_PROVIDER."""
    if settings.ai_provider == "mock":
        return MockAIProvider()
    return GeminiAIProvider(settings=settings)


def get_diagnosis_service(
    provider: AIProvider = Depends(get_ai_provider),
) -> DiagnosisService:
    """Створює сервіс діагностики з інжектованим AI-провайдером."""
    return DiagnosisService(provider=provider)
