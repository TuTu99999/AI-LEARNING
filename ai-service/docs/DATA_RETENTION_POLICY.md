# Evaluation data retention policy

- Temporary uploaded audio is deleted immediately after transcription and feature extraction.
- Raw audio must not be inserted into FAISS, logs or prompts beyond the active request.
- Secure object-storage audio references may live for at most `AUDIO_RETENTION_HOURS`
  (default 24 hours), then must be deleted by the owning backend/storage service.
- Completed job input payloads are purged from the SQLite job store; derived result,
  versions, evidence IDs and non-sensitive aggregate metrics may remain for audit.
- API keys, signed URL query strings, system prompts and chain-of-thought are never logged.
- Learner submissions cannot become training/RAG data without consent, anonymization
  and the DRAFT → VALIDATED → APPROVED workflow.
