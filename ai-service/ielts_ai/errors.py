"""Domain errors returned by API routes."""


class ValidationError(ValueError):
    """The caller supplied an invalid grading request."""


class ModelResponseError(ValueError):
    """The LLM response did not satisfy the expected contract."""


class VersionConflictError(ValueError):
    """The caller requested a contract or corpus version not loaded here."""
