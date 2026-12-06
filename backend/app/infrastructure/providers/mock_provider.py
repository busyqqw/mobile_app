"""Детермінований Mock-провайдер AI для тестів та автономного режиму без зовнішнього API."""

from app.domain.errors import DomainError
from app.domain.models import DiagnosisInput, DiagnosisOutput, KeySource

_MOCK_DISCLAIMER = (
    "Тестова відповідь Mock-провайдера. Для живої AI-оцінки перемкніть AI_PROVIDER=gemini."
)


class MockAIProvider:
    """Взаємозамінний локальний провайдер, що не звертається до мережі."""

    def __init__(
        self,
        model_name: str = "mock-autocare-v1",
        simulated_error: DomainError | None = None,
    ) -> None:
        self._model_name = model_name
        self._simulated_error = simulated_error

    def provider_name(self) -> str:
        return "mock"

    def active_model(self) -> str:
        return self._model_name

    def resolve_key_status(self, override_api_key: str | None = None) -> tuple[bool, KeySource]:
        return True, "mock"

    async def generate_diagnosis(
        self,
        data: DiagnosisInput,
        override_api_key: str | None = None,
    ) -> DiagnosisOutput:
        if self._simulated_error is not None:
            raise self._simulated_error

        text = data.symptom.lower()

        if any(word in text for word in ("оливи", "мастила", "тиск", "дим", "перегрів")):
            return DiagnosisOutput(
                urgency="high",
                summary=(
                    "Симптом вказує на потенційно критичну несправність вузлів двигуна. "
                    "Рекомендовано безпечно зупинити автомобіль і перевірити рівень технічних рідин."
                ),
                possible_causes=[
                    "Критично низький рівень або витік моторної оливи",
                    "Несправність датчика тиску або масляного насоса",
                    "Порушення герметичності охолоджувальної або масляної системи",
                ],
                checklist=[
                    "Негайно зупиніться на узбіччі та вимкніть двигун",
                    "Після охолодження перевірте рівень оливи щупом та наявність підтікань під авто",
                    "У разі підтвердження витоку скористайтеся евакуатором до СТО",
                ],
                disclaimer=_MOCK_DISCLAIMER,
                processing_ms=12,
            )

        if any(word in text for word in ("гальм", "скрип", "колод", "диск")):
            return DiagnosisOutput(
                urgency="medium",
                summary=(
                    "Скрип під час гальмування найчастіше пов'язаний зі зносом колодок "
                    "або потраплянням бруду на гальмівний механізм."
                ),
                possible_causes=[
                    "Знос фрикційного шару гальмівних колодок",
                    "Потрапляння піску, бруду або вологи між колодкою та диском",
                    "Підклинювання напрямних супорта",
                ],
                checklist=[
                    "Огляньте товщину гальмівних колодок через спиці колісного диска",
                    "Перевірте рівень гальмівної рідини в бачку",
                    "Заплануйте огляд гальмівної системи на СТО найближчим часом",
                ],
                disclaimer=_MOCK_DISCLAIMER,
                processing_ms=10,
            )

        if any(word in text for word in ("то", "регламент", "запас ходу", "батаре")):
            return DiagnosisOutput(
                urgency="low",
                summary=(
                    f"Запит стосується регламентної або сезонної перевірки на пробігу {data.mileage_km} км. "
                    "Експлуатацію можна продовжувати у звичному режимі з плановим оглядом."
                ),
                possible_causes=[
                    "Настання планового інтервалу заміни витратних матеріалів",
                    "Сезонне навантаження на акумулятор та систему клімату",
                ],
                checklist=[
                    "Звірте перелік робіт із сервісною книжкою для поточного пробігу",
                    "Перевірте стан фільтрів салону, повітря та рівень технічних рідин",
                ],
                disclaimer=_MOCK_DISCLAIMER,
                processing_ms=8,
            )

        return DiagnosisOutput(
            urgency="medium",
            summary=(
                "Отримано первинну оцінку за описом симптому. Бажано провести комп'ютерну "
                "та візуальну перевірку на СТО для точного визначення причини."
            ),
            possible_causes=[
                "Знос або забруднення суміжного вузла",
                "Несправність датчика або контактного з'єднання",
            ],
            checklist=[
                "Зверніть увагу, чи повторюється симптом на холодну та після прогріву",
                "Зафіксуйте додаткові індикатори на панелі приладів перед візитом на СТО",
            ],
            disclaimer=_MOCK_DISCLAIMER,
            processing_ms=9,
        )
