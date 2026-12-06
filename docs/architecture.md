# Концептуальна архітектура — AutoCare AI

Цей документ описує початкову архітектуру мобільного AI-додатку **AutoCare AI** для Лабораторної роботи №1.

## Загальна схема взаємодії

```mermaid
flowchart LR
    User["Користувач (Водій)"] --> UI["Mobile App (Android / Kotlin + Jetpack Compose)"]

    subgraph Android["Мобільний клієнт (mobile/)"]
        UI --> VM["ViewModel / State Management"]
        VM --> Repo["Repository (Mock / Real Data Provider)"]
        Repo --> Net["Network Client (Retrofit + OkHttp)"]
        Repo --> LocalDB[("Local DB (Room - історія та журнал ТО)")]
    end

    Net <-->|"HTTPS / JSON (REST API)"| API["Backend API (backend/ · Python + FastAPI + Pydantic)"]

    subgraph Server["Серверна частина"]
        API --> AIService["AI Service / Prompt Builder"]
        Env[".env (GEMINI_API_KEY)"] -.-> AIService
    end

    AIService <-->|"HTTPS / API Key"| Gemini["Зовнішній AI API (Gemini API)"]
```

## Опис основних компонентів

1. **Mobile App (`mobile/`, Android / Kotlin / Jetpack Compose)**
   - **UI-шар:** екрани введення симптомів/параметрів авто, відображення рекомендацій та історії сервісних записів із дотриманням принципів Material 3.
   - **ViewModel / State Management:** керує станами екрана (порожній стан, завантаження, помилка, успішний результат).
   - **Repository:** абстрагує джерело даних (підтримка перемикання між Mock-реалізацією для локальної перевірки та Real-клієнтом).
   - **Network Client (Retrofit + OkHttp):** обмін JSON-повідомленнями з FastAPI-бекендом.
   - **Local DB (Room):** локальне збереження історії діагностик і записів ТО для офлайн-доступу.

2. **Backend API (`backend/`, Python / FastAPI / Pydantic)**
   - Приймає типізовані HTTP-запити від Android-клієнта, виконує валідацію вхідних даних.
   - Формує промпт для зовнішнього AI API та приводить відповідь моделі до єдиного структурованого JSON-контракту.
   - Ізолює API-ключі (`GEMINI_API_KEY`) на стороні сервера через `.env`, не передаючи секрети в мобільний клієнт.

3. **Зовнішній AI API (Gemini API)**
   - Виконує семантичний аналіз опису несправності, OBD-II коду чи регламенту ТО та генерує структуровану відповідь українською мовою.
