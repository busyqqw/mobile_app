"""Детермінований Mock-провайдер AI для тестів та автономного режиму без зовнішнього API."""

import re

from app.domain.errors import DomainError
from app.domain.models import DiagnosisInput, DiagnosisOutput, KeySource
from app.domain.rules import assess_input_sufficiency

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

        is_sufficient, insuff_summary, questions = assess_input_sufficiency(data)
        if not is_sufficient:
            return DiagnosisOutput(
                urgency="low",
                summary=insuff_summary,
                possible_causes=[],
                checklist=[],
                disclaimer=_MOCK_DISCLAIMER,
                processing_ms=6,
                result_status="insufficient_data",
                clarifying_questions=questions,
            )

        text = data.symptom.lower()
        code = data.obd_code.strip().upper()
        cond = data.driving_condition.strip()
        cond_note = f" (умови прояву: {cond})" if cond else ""

        if code:
            if code == "P0420":
                return DiagnosisOutput(
                    urgency="medium",
                    summary=(
                        f"Код {code}{cond_note} вказує на зниження ефективності каталітичного "
                        "нейтралізатора або похибку показань другого кисневого датчика."
                    ),
                    possible_causes=[
                        "Знос або забруднення каталізатора після тривалого пробігу",
                        "Некоректна робота нижнього лямбда-зонда чи підсос повітря у випуск",
                        "Наслідки неякісного пального",
                    ],
                    checklist=[
                        "Перевірте герметичність випускної системи до та після каталізатора",
                        "Оцініть графіки обох датчиків кисню на СТО через діагностичний сканер",
                        "За можливості перевірте якість пального під час наступної заправки",
                    ],
                    disclaimer=_MOCK_DISCLAIMER,
                    processing_ms=9,
                )
            if code.startswith("P030"):
                return DiagnosisOutput(
                    urgency="high",
                    summary=(
                        f"Код {code}{cond_note} сигналізує про пропуски запалювання, що може "
                        "пошкодити каталізатор і спричиняти вібрацію двигуна."
                    ),
                    possible_causes=[
                        "Знос свічок запалювання або несправність котушки",
                        "Забруднення паливної форсунки або підсос повітря",
                        "Зниження компресії в одному з циліндрів",
                    ],
                    checklist=[
                        "Уникайте високих обертів та тривалого руху з троїнням двигуна",
                        "Перевірте стан свічок і роз'ємів котушок запалювання",
                        "Зверніться на СТО для заміру тиску палива й діагностики запалювання",
                    ],
                    disclaimer=_MOCK_DISCLAIMER,
                    processing_ms=10,
                )
            return DiagnosisOutput(
                urgency="medium",
                summary=(
                    f"Зафіксовано код {code}{cond_note} для {data.car_model or 'авто'} на пробігу "
                    f"{data.mileage_km} км. Необхідне зчитування супутніх параметрів роботи системи."
                ),
                possible_causes=[
                    f"Відхилення сигналу датчика або виконавчого вузла за контуром {code[0]}",
                    "Тимчасове порушення контакту в проводці або роз'ємі",
                ],
                checklist=[
                    "Зафіксуйте стоп-кадр (freeze frame) помилки перед її скиданням",
                    "Перевірте візуально цілісність роз'ємів та проводки відповідного вузла",
                    "Проведіть комп'ютерну діагностику на СТО з перевіркою живих параметрів",
                ],
                disclaimer=_MOCK_DISCLAIMER,
                processing_ms=9,
            )

        if any(word in text for word in ("оливи", "мастила", "тиск", "дим", "перегрів")):
            return DiagnosisOutput(
                urgency="high",
                summary=(
                    f"Симптом{cond_note} вказує на потенційно критичну несправність вузлів двигуна. "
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
                    f"Скрип під час гальмування{cond_note} найчастіше пов'язаний зі зносом колодок "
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

        if re.search(r"\bто\b", text) or any(
            word in text for word in ("регламент", "запас ходу", "батаре", "обслуговуван")
        ):
            return DiagnosisOutput(
                urgency="low",
                summary=(
                    f"Запит стосується регламентної або сезонної перевірки на пробігу {data.mileage_km} км{cond_note}. "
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
                f"Отримано первинну оцінку за описом симптому{cond_note}. Бажано провести комп'ютерну "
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
