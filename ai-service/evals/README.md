# Phase 0 baseline

Đây là baseline của kiến trúc hiện tại trước khi triển khai schema v2, Hybrid
RAG và multi-agent. Dataset trong thư mục này là `unlabeled_seed`, không phải
golden set và không được dùng để tuyên bố độ chính xác IELTS.

## Current architecture snapshot

```text
Android (Retrofit)
        |
        +-- POST /ielts/writing/evaluate-by-question
        +-- POST /ielts/speaking/evaluate-by-question
        +-- POST /userexamparts/writing/submit
        +-- POST /userexamparts/speaking/submit
        |
Spring Boot
        |
        | synchronous HTTP
        v
AI service
        |
        +-- POST /api/writing/evaluate
        |      -> validate request
        |      -> FastEmbed ONNX -> Writing FAISS anchors
        |      -> one LLM examiner call
        |      -> JSON parse + deterministic band normalization
        |
        +-- POST /api/speaking/transcribe
        |      -> faster-whisper / CTranslate2
        |
        +-- POST /api/speaking/evaluate
               -> normalize transcript responses
               -> FastEmbed ONNX -> Speaking anchors + question topics
               -> one LLM examiner call
               -> JSON parse + deterministic band normalization
```

Current runtime is synchronous. It has no Analyzer/Reviewer split, BM25/RRF,
async evaluation job or schema v2 yet.

Current persistence behavior observed in Spring Boot:

- Writing recalculates the final `UserExamPart` band from submitted Task 1 and
  Task 2 bands with weights 1:2. Individual task bands and criterion values are
  still supplied by Android after its earlier AI calls.
- Speaking `/userexamparts/speaking/submit` currently trusts the
  client-provided `overallBand` and optional part scores. This is a frozen
  baseline risk to address in a later contract/backend phase; Phase 0 does not
  silently change production behavior.

## Current Android/Spring endpoint inventory

| Layer | Method | Endpoint | Role |
|---|---|---|---|
| Android → backend | POST | `/ielts/writing/evaluate-by-question` | Evaluate one Writing task |
| Android → backend | POST | `/ielts/speaking/evaluate-by-question` | Evaluate one Speaking audio answer |
| Android → backend | POST | `/userexamparts/writing/submit` | Persist both Writing task results |
| Android → backend | POST | `/userexamparts/speaking/submit` | Persist Speaking result |
| Backend → AI | POST | `/api/writing/evaluate` | Current Writing grader |
| Backend → AI | POST | `/api/speaking/transcribe` | Local ASR |
| Backend → AI | POST | `/api/speaking/evaluate` | Current Speaking grader |

## AI-service endpoint inventory

| Method | Endpoint | Role |
|---|---|---|
| GET | `/api/health` | Runtime/model/index metadata |
| GET | `/api/speaking/questions/search` | Semantic question search |
| POST | `/api/speaking/transcribe` | Audio transcription |
| POST | `/api/speaking/evaluate` | Current Speaking grader |
| POST | `/api/writing/evaluate` | Current Writing grader |
| POST | `/api/examples/add` | Add an in-memory/index anchor |
| POST | `/api/examples/search` | Inspect vector retrieval |
| POST | `/api/admin/reload-examples` | Rebuild all indexes |
| GET | `/api/admin/rag-examples` | Inspect indexed anchors |
| GET | `/api/admin/examples/stats` | Anchor statistics |

## Run

From `ai-service`:

```powershell
.\venv\Scripts\python.exe .\evals\run_baseline.py
```

The command loads the production application in-process, runs four Writing and
Speaking seed cases five times each, and writes
`evals/reports/baseline-<date>.json`.

Useful options:

```powershell
.\venv\Scripts\python.exe .\evals\run_baseline.py --repeats 1
.\venv\Scripts\python.exe .\evals\run_baseline.py --report-name baseline-local.json
```

The report stores:

- version lock and dataset SHA-256;
- raw LLM output and parsed API output;
- HTTP/JSON/validation errors;
- latency summary and each request latency;
- score distribution;
- per-case repeated band spread.

Do not compare two reports as the same configuration if their
`version_lock_hash` or dataset SHA-256 differs.
