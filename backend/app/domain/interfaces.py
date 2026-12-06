"""Інтерфейси (Protocol) для зовнішніх залежностей доменного сервісу."""

from typing import Protocol

from app.domain.models import DiagnosisInput, DiagnosisOutput, KeySource


class AIProvider(Protocol):
    """Абстрактний контракт AI-провайдера для аналізу симптомів авто."""

    def provider_name(self) -> str:
        """Назва провайдера ('gemini' або 'mock')."""
        ...

    def active_model(self) -> str:
        """Ідентифікатор активної моделі."""
        ...

    def resolve_key_status(self, override_api_key: str | None = None) -> tuple[bool, KeySource]:
        """Визначає готовність провайдера та джерело ключа без розкриття секрету."""
        ...

    async def generate_diagnosis(
        self,
        data: DiagnosisInput,
        override_api_key: str | None = None,
    ) -> DiagnosisOutput:
        """Виконує аналіз симптому й повертає структуровану доменну відповідь."""
        ...
