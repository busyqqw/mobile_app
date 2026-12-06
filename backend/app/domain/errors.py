"""Доменні помилки, незалежні від HTTP-кодів і конкретного AI-провайдера."""


class DomainError(Exception):
    """Базова контрольована доменна помилка без технічних секретів."""

    error_code: str = "DOMAIN_ERROR"

    def __init__(self, message: str, error_code: str | None = None) -> None:
        super().__init__(message)
        self.message = message
        if error_code is not None:
            self.error_code = error_code


class AIKeyMissingError(DomainError):
    error_code = "AI_KEY_MISSING"


class AIAuthError(DomainError):
    error_code = "AI_AUTH_ERROR"


class AIBadRequestError(DomainError):
    error_code = "AI_BAD_REQUEST"


class AIModelNotFoundError(DomainError):
    error_code = "AI_MODEL_NOT_FOUND"


class AIRateLimitError(DomainError):
    error_code = "AI_RATE_LIMIT"


class AITimeoutError(DomainError):
    error_code = "AI_TIMEOUT"


class AIProviderUnavailableError(DomainError):
    error_code = "AI_PROVIDER_ERROR"


class AIInvalidResponseError(DomainError):
    error_code = "AI_INVALID_FORMAT"
