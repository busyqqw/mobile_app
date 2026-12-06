"""Централізована конфігурація бекенду через змінні середовища (.env)."""

from functools import lru_cache
from pathlib import Path
from typing import Literal
from pydantic_settings import BaseSettings, SettingsConfigDict

# app/core/config.py -> parents[2] = backend/, parents[3] = App/
_BACKEND_DIR = Path(__file__).resolve().parents[2]
_REPO_ROOT = Path(__file__).resolve().parents[3]


class Settings(BaseSettings):
    """Налаштування серверного застосунку AutoCare AI."""

    ai_provider: Literal["gemini", "mock"] = "gemini"
    gemini_api_key: str = ""
    gemini_model: str = "gemini-4-hydrogen"
    backend_host: str = "0.0.0.0"
    backend_port: int = 8000
    request_timeout_seconds: float = 45.0
    app_env: str = "development"

    model_config = SettingsConfigDict(
        env_file=(_REPO_ROOT / ".env", _BACKEND_DIR / ".env"),
        env_file_encoding="utf-8",
        extra="ignore",
    )

    def has_configured_api_key(self) -> bool:
        """Перевіряє, чи заданий реальний ключ (не порожній і не шаблонна заглушка)."""
        key = self.gemini_api_key.strip()
        return bool(key) and key != "your_gemini_api_key_here"


@lru_cache
def get_settings() -> Settings:
    """Повертає кешований екземпляр налаштувань."""
    return Settings()
