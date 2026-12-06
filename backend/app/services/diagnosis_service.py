"""Application-сервіс первинної діагностики авто, незалежний від FastAPI та провайдера."""

from app.domain.interfaces import AIProvider
from app.domain.models import DiagnosisInput, DiagnosisOutput, HealthInfo


class DiagnosisService:
    """Координує сценарії перевірки стану сервісу та аналізу симптомів авто."""

    def __init__(self, provider: AIProvider) -> None:
        self._provider = provider

    def get_health(self, override_api_key: str | None = None) -> HealthInfo:
        """Повертає агрегований стан доступності обраного AI-провайдера без секретів."""
        ai_configured, key_source = self._provider.resolve_key_status(override_api_key)
        return HealthInfo(
            ai_configured=ai_configured,
            key_source=key_source,
            model=self._provider.active_model(),
            provider=self._provider.provider_name(),
        )

    async def diagnose(
        self,
        data: DiagnosisInput,
        override_api_key: str | None = None,
    ) -> DiagnosisOutput:
        """Делегує генерацію висновку діагностики поточному AIProvider."""
        return await self._provider.generate_diagnosis(
            data=data,
            override_api_key=override_api_key,
        )
