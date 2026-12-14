"""Environment-backed application configuration."""

from __future__ import annotations

import os
from dataclasses import dataclass
from pathlib import Path

from dotenv import load_dotenv


PROJECT_ROOT = Path(__file__).resolve().parents[1]
load_dotenv(PROJECT_ROOT / ".env", override=True)


def _csv(name: str, default: str) -> tuple[str, ...]:
    return tuple(item.strip() for item in os.getenv(name, default).split(",") if item.strip())


@dataclass(frozen=True)
class Settings:
    project_root: Path = PROJECT_ROOT
    rag_examples_path: Path = PROJECT_ROOT / "rag_examples.json"
    question_bank_path: Path = PROJECT_ROOT / "speaking_question_bank.json"
    rubric_documents_path: Path = (
        PROJECT_ROOT
        / "data"
        / "rubrics"
        / "ielts-public-2025-01"
        / "criteria.jsonl"
    )
    writing_error_guidance_path: Path = (
        PROJECT_ROOT / "data" / "error_guidance" / "writing_v1.jsonl"
    )
    speaking_error_guidance_path: Path = (
        PROJECT_ROOT / "data" / "error_guidance" / "speaking_v1.jsonl"
    )

    embedding_model: str = os.getenv(
        "EMBEDDING_MODEL", "sentence-transformers/all-MiniLM-L6-v2"
    )
    embedding_cache_path: Path = Path(
        os.getenv(
            "EMBEDDING_CACHE_PATH",
            str(PROJECT_ROOT / "models" / "embedding"),
        )
    )
    embedding_dimension: int = int(os.getenv("EMBEDDING_DIMENSION", "384"))
    embedding_batch_size: int = int(os.getenv("EMBEDDING_BATCH_SIZE", "64"))
    embedding_threads: int = int(os.getenv("EMBEDDING_THREADS", "4"))

    llm_api_key: str = os.getenv("OPENAI_API_KEY") or os.getenv("GROQ_API_KEY", "")
    llm_base_url: str = os.getenv(
        "OPENAI_BASE_URL", "https://api.groq.com/openai/v1"
    ).rstrip("/")
    llm_model: str = os.getenv("OPENAI_MODEL") or os.getenv(
        "GROQ_MODEL", "openai/gpt-oss-120b"
    )
    llm_fallback_enabled: bool = (
        os.getenv("LLM_FALLBACK_ENABLED", "true").lower() == "true"
    )
    llm_fallback_api_key: str = os.getenv("GEMINI_API_KEY", "")
    llm_fallback_base_url: str = os.getenv(
        "GEMINI_BASE_URL",
        "https://generativelanguage.googleapis.com/v1beta/openai",
    ).rstrip("/")
    llm_fallback_model: str = os.getenv("GEMINI_MODEL", "gemini-2.5-flash")
    llm_timeout_seconds: int = int(os.getenv("LLM_TIMEOUT_SECONDS", "120"))
    llm_reasoning_effort: str = os.getenv("LLM_REASONING_EFFORT", "low")
    llm_score_max_tokens: int = int(os.getenv("LLM_SCORE_MAX_TOKENS", "600"))
    llm_review_max_tokens: int = int(os.getenv("LLM_REVIEW_MAX_TOKENS", "900"))
    llm_feedback_max_tokens: int = int(os.getenv("LLM_FEEDBACK_MAX_TOKENS", "1200"))
    rubric_version: str = os.getenv(
        "RUBRIC_VERSION", "ielts-public-2025-01"
    )
    retrieval_context_token_budget: int = int(
        os.getenv("RETRIEVAL_CONTEXT_TOKEN_BUDGET", "1500")
    )
    retrieval_rrf_constant: int = int(os.getenv("RETRIEVAL_RRF_CONSTANT", "60"))
    reviewer_model_confidence_threshold: float = float(
        os.getenv("REVIEWER_MODEL_CONFIDENCE_THRESHOLD", "0.75")
    )
    reviewer_criterion_confidence_threshold: float = float(
        os.getenv("REVIEWER_CRITERION_CONFIDENCE_THRESHOLD", "0.65")
    )
    writing_task1_band_offset: float = float(
        os.getenv("WRITING_TASK1_BAND_OFFSET", "0.0")
    )
    # Luna over-scored Task 2 by +0.875 on the versioned Mock 01 development
    # slice. A conservative half-band correction reduced every case to the
    # accepted +/-0.5 range. Replace this with human-gold calibration later.
    writing_task2_band_offset: float = float(
        os.getenv("WRITING_TASK2_BAND_OFFSET", "0.0")
    )

    whisper_model: str = os.getenv("WHISPER_MODEL", "base")
    whisper_cache_path: Path = Path(os.getenv("WHISPER_CACHE_PATH", str(PROJECT_ROOT / "models" / "whisper")))
    whisper_device: str = os.getenv("WHISPER_DEVICE", "cpu")
    whisper_compute_type: str = os.getenv("WHISPER_COMPUTE_TYPE", "int8")
    whisper_cpu_threads: int = int(os.getenv("WHISPER_CPU_THREADS", "4"))
    whisper_language: str = os.getenv("WHISPER_LANGUAGE", "en")
    whisper_beam_size: int = int(os.getenv("WHISPER_BEAM_SIZE", "1"))
    pronunciation_max_analysis_seconds: float = float(
        os.getenv("PRONUNCIATION_MAX_ANALYSIS_SECONDS", "32")
    )

    job_store_path: Path = Path(
        os.getenv("AI_JOB_STORE_PATH", str(PROJECT_ROOT / "data" / "runtime" / "evaluation_jobs.sqlite3"))
    )
    job_workers: int = int(os.getenv("AI_JOB_WORKERS", "2"))
    job_queue_capacity: int = int(os.getenv("AI_JOB_QUEUE_CAPACITY", "20"))
    job_timeout_seconds: int = int(os.getenv("AI_JOB_TIMEOUT_SECONDS", "300"))
    rollout_mode: str = os.getenv("AI_ROLLOUT_MODE", "shadow")
    canary_percentage: int = int(os.getenv("AI_CANARY_PERCENTAGE", "0"))
    audio_retention_hours: int = int(os.getenv("AUDIO_RETENTION_HOURS", "24"))
    cache_ttl_hours: int = int(os.getenv("AI_CACHE_TTL_HOURS", "24"))
    prewarm_embedding: bool = os.getenv("AI_PREWARM_EMBEDDING", "true").lower() == "true"
    prewarm_provider: bool = os.getenv("AI_PREWARM_PROVIDER", "true").lower() == "true"
    prewarm_speech: bool = os.getenv("AI_PREWARM_SPEECH", "true").lower() == "true"

    host: str = os.getenv("AI_SERVICE_HOST", "0.0.0.0")
    port: int = int(os.getenv("AI_SERVICE_PORT", "5000"))
    cors_origins: tuple[str, ...] = _csv(
        "CORS_ORIGINS",
        "http://localhost:5173,http://localhost:3000,http://localhost",
    )

    @property
    def embedding_backend(self) -> str:
        return "fastembed-onnx"

    def index_prefix(self, name: str) -> Path:
        return self.project_root / name
