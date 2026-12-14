# IELTS AI service

## NeMo Guardrails

AI service dùng `nemoguardrails==0.24.1`, bật tại `LlmClient.complete()`.
Cấu hình Colang/YAML: `ielts_ai/guardrails/rails.co`, `config.yml`.
Actions và policy version: `ielts_ai/guardrails/__init__.py`.

- Input rails kiểm tra prompt trước khi gọi provider, bao gồm bài làm và RAG context.
- Output rails chặn mẫu key/token và key provider đang cấu hình trước khi trả kết quả.
- Validation-only: không gọi thêm LLM, không tải model bảo vệ, không dùng PyTorch.
- Không sửa nội dung bài hoặc điểm một cách âm thầm. JSON Schema, evidence và band
  validators vẫn chạy riêng; NeMo không thay thế các bộ kiểm tra này.
- Runtime Colang tách theo thread để không chia sẻ trạng thái giữa bài làm.
- Cache identity có policy version; khi đổi policy cần tăng `POLICY_VERSION`.
- Các rule hiện tại chỉ nhận diện nhóm injection đã định nghĩa, có thể bỏ sót
  cách diễn đạt khác hoặc chặn nhầm bài đang trích dẫn một câu tấn công.
- Retrieval rails chạy qua Colang custom action sau RRF, trước Context Builder;
  từng chunk bị loại có document ID và reason, không ghi nội dung nhạy cảm vào log.
- Dialog rails phân loại yêu cầu từ/cụm từ hoặc chỉ trả lời; Execution rails chỉ
  cho phép `save_vocabulary` với term đúng yêu cầu, confidence và quiz hợp lệ.
- Chatbot Java gọi `/internal/guardrails/dialog` trước provider và
  `/internal/guardrails/execution` trước khi lưu. Java vẫn gọi provider, parse JSON,
  kiểm tra quyền tài khoản và lưu database. Python không nhận userId để ghi dữ liệu.
- Endpoint policy chỉ chấp nhận loopback, không được Nginx proxy ra ngoài.
  NeMo lỗi/mất kết nối thì không cho phép lưu, không bỏ qua policy để tiếp tục.
- Các flow Retrieval/Dialog/Execution dùng event API của LLMRails, không giả
  lập bằng `check()` input/output. Chúng không gọi thêm model.

Cài dependencies bằng Python của môi trường đang dùng:

```powershell
.\.venv\Scripts\python.exe -m pip install -r .\requirements_rag.txt
.\.venv\Scripts\python.exe -m pytest tests/test_nemo_guardrails.py -q
```

Khi Docker Engine chạy được, từ thư mục project có thể build đầy đủ bằng
`docker compose build english` và chạy `docker compose up -d --no-build english`.
Để cập nhật nhỏ từ image local có sẵn và web đã build, dùng
`docker build -f docker/audit-fix.Dockerfile -t easyenglish-all-in-one:local .`.
Health `/api/health` của AI (qua web là `/health`) có trường `guardrails` để
xác nhận mode và policy đang chạy.

## Luồng xử lý hiện tại

### Writing

```text
request -> Pydantic validate -> deterministic preprocessor -> Analyzer Agent
        -> Hybrid Retriever (FAISS + BM25 + metadata + weighted RRF)
        -> Examiner Agent -> evidence/rule validation
        -> conditional Reviewer Agent -> response
```

### Speaking

```text
audio -> faster-whisper (CTranslate2) -> transcript
audio -> mono 16 kHz -> quality/VAD/fluency features
                    -> ONNX speech-to-IPA + reference-guided CTC timing
                    -> vowel energy/duration prominence + Praat F0 contours
transcript + audio features -> deterministic Speaking Analyzer
                            -> Hybrid Retriever
                            -> Examiner -> Validator -> conditional Reviewer
                            -> response (Pronunciation requires audio evidence)
```

LLM đề xuất điểm từng tiêu chí và feedback. Code bắt buộc đủ bốn tiêu chí,
chuẩn hóa về nửa band, giới hạn 0-9 và tự tính lại `overall_band`.

### Cài phần phân tích phát âm local

Chạy trong `ai-service`, dùng Python của virtualenv hiện có:

```powershell
.\venv\Scripts\python.exe -m pip install -r .\requirements_rag.txt
.\venv\Scripts\python.exe .\scripts\setup_pronunciation.py
.\venv\Scripts\python.exe .\api_service_rag.py
```

Script setup tải model ONNX q4 đã khóa revision vào `models/pronunciation`
(weight khoảng 90 MB, không track Git). Inference dùng CPU và không cần PyTorch;
không âm thầm tải model khi user upload. Nếu thiếu model, giữ số đo F0 có thể
đo được, đánh dấu phần IPA/trọng âm `UNAVAILABLE`, toàn phân tích `PARTIAL`.

`audio_features.pronunciation_analysis` chứa:

- `phonemes`: IPA dự đoán từ waveform, đối chiếu từ điển theo mốc thời gian.
- `word_stress`: ước lượng prominence nguyên âm bằng năng lượng/thời lượng.
- `prosody`: F0 trung vị, độ rộng cao độ P10–P90 và xu hướng cuối đoạn.

IPA nhận dạng không có dấu trọng âm. Dấu trọng âm trong `expected_ipa` đến từ
từ điển CMU; model không trực tiếp nhận dạng nhãn trọng âm. Timing CTC có hướng
dẫn từ ASR/từ điển; khoảng cách IPA **không phải PER trên dữ liệu gold**.
Prominence/F0 không tự chứng minh trọng âm/ngữ điệu đúng hoặc sai. Các nghi vấn
cần nghe lại; biến thể accent khác US không tự coi là lỗi.

Audio hợp lệ, kể cả TTS, được chấm đủ bốn tiêu chí trong chế độ
`EXPERIMENTAL`. Transcript-only vẫn không được suy ra Pronunciation.
Feedback Agent sinh lời khuyên; riêng nhận xét phát âm khi có phân tích mới
được code format từ số đo thật để không biến cờ null/false thành lỗi.
Backend lưu phân tích của cả ba part cùng history; UI hiển thị giải thích trong
nhận xét và Learn → View Details. Kết quả cũ không tự được phân tích lại.

Phân tích này bổ sung thời gian ở bước upload/transcribe, không nằm trong
đường score-only. Xem đo đạc và giới hạn tại
[báo cáo phonetic Mock 01](evals/reports/MOCK01_SPEAKING_PHONETIC_2026-10-08.md).

## Thành phần

- `api_service_rag.py`: entrypoint tương thích lệnh chạy cũ.
- `ielts_ai/app.py`: application factory và dependency wiring.
- `ielts_ai/routes/`: health, Writing, Speaking và admin.
- `ielts_ai/embedding.py`: FastEmbed chạy model MiniLM bằng ONNX Runtime.
- `ielts_ai/vector_store.py`: cosine search bằng FAISS và manifest kiểm tra
  compatibility của index.
- `ielts_ai/transcription.py`: faster-whisper CPU int8, lazy-load.
- `ielts_ai/prompts.py`: prompt tập trung và có version.
- `ielts_ai/scoring.py`: luật tính điểm deterministic.
- `ielts_ai/grading.py`: service chấm điểm độc lập với Flask routes.
- `ielts_ai/schemas/`: model-output schema và API contract v2.
- `ielts_ai/curation/`: schema, dedup, leakage và agreement checks cho Phase 2.
- `ielts_ai/retrieval/`: BM25, weighted RRF, metadata filter, context budget và retrieval audit.
- `ielts_ai/writing/`: deterministic preprocessing, strict schemas và Writing orchestrator.
- `ielts_ai/agents/writing.py`: Analyzer, Examiner và conditional Reviewer agents.
- `ielts_ai/validation/`: evidence validation và deterministic review rules.
- `ielts_ai/speaking/`: audio preprocessing, strict schemas và Speaking pipeline.
- `ielts_ai/jobs.py`, `ielts_ai/orchestrator.py`: persistent async job state machine.
- `ielts_ai/rollout.py`: shadow/canary routing và operational metrics.

## Dữ liệu và index

- `rag_examples.json`: scored anchors cho Writing và Speaking.
- `speaking_question_bank.json`: question bank, không dùng làm scored anchor.
- `faiss_speaking.*`: Speaking anchors.
- `faiss_writing.*`: Writing anchors.
- `faiss_speaking_questions.*`: Speaking question retrieval.

Index mang manifest gồm backend, model, dimension, metric và format version.
Khi đổi embedding backend/model hoặc số lượng corpus, service tự rebuild để
không trộn vector cũ với vector mới.

## API contract

Xem danh sách endpoint và lệnh chạy tại [HUONG_DAN_CHAY.md](./HUONG_DAN_CHAY.md).
Spring Boot vẫn có thể gọi các URL cũ; refactor không đổi endpoint chính hay tên các
trường `overall_band`, `criteria_scores`, `detailed_feedback`, `strengths` và
`areas_for_improvement`.

Contract có version dùng cho migration nằm tại `/internal/v2/models`,
`/internal/v2/writing/evaluate` và `/internal/v2/speaking/evaluate`. Request v2
bắt buộc gửi request ID, idempotency key và toàn bộ version lock fields.

Luồng async tối ưu latency:

- `POST /api/evaluations/{writing|speaking}`: tạo job score-only.
- `GET /api/evaluations/{jobId}`: lấy điểm; `result.score_status` là
  `PROVISIONAL` khi Reviewer đang chạy nền và chuyển thành `FINAL` sau review.
- `POST /api/evaluations/{jobId}/feedback`: yêu cầu Feedback Agent chạy nền.
- `result.feedback_status`: `NOT_REQUESTED`, `QUEUED`, `GENERATING`, `COMPLETED`
  hoặc `FAILED`.

Fast path chỉ gọi Examiner LLM. Analyzer là code deterministic; Reviewer và
Feedback Agent không chặn màn hình điểm.

## Quality gates

```powershell
# Python unit/API tests
.\venv\Scripts\python.exe -m unittest discover -s tests -v

# Structured-output live reliability batch
.\venv\Scripts\python.exe -u .\evals\run_baseline.py --phase 1 --repeats 5 `
  --report-name phase1-reliability-2026-09-22.json

# Phase 2 metadata, exact + semantic duplicate and leakage checks
.\venv\Scripts\python.exe -u .\scripts\prepare_phase2_data.py --semantic

# Phase 2.1: phân tích disagreement và audit lại 41 Writing cases
.\venv\Scripts\python.exe -u .\scripts\analyze_writing_calibration.py
.\venv\Scripts\python.exe -u .\evals\run_phase21_writing_regrade.py --resume

# Phase 3: retrieval evaluation, hybrid so với vector-only
.\venv\Scripts\python.exe -u .\evals\run_retrieval_evaluation.py

# Phase 4: Writing Task 1 + Task 2 development evaluation
.\venv\Scripts\python.exe -u .\evals\run_writing_pipeline_evaluation.py --resume

# Phase 5: audio quality/VAD/fluency fixtures
.\venv\Scripts\python.exe -u .\evals\run_phase5_audio_evaluation.py

# Phase 6: persistent jobs, idempotency, failure and concurrency
.\venv\Scripts\python.exe -u .\evals\run_phase6_job_evaluation.py

# Phase 7: development-only ablation, threshold and slices
.\venv\Scripts\python.exe -u .\evals\run_phase7_calibration.py

# Phase 8: local shadow/canary/monitoring simulation
.\venv\Scripts\python.exe -u .\evals\run_phase8_rollout_simulation.py
```

`data/anchors/*_approved.jsonl` là snapshot corpus đã vượt qua demo gate.
`data/anchors/*_candidates*.jsonl` chỉ chứa dữ liệu nháp và không được đưa vào
runtime index. Trước khi rollout, kiểm tra `release_scope`, `demo_blockers` và
`production_blockers` trong `data/reports/phase2-curation-report.json`.

Phase reports:

- `data/reports/phase2.1-writing-calibration.json`: phân tích disagreement ban đầu.
- `evals/reports/phase2.1-writing-regrade.json`: audit regrade cấu hình khóa.
- `evals/reports/phase3-retrieval.json`: Recall/nDCG và cross-skill/task checks.
- `evals/reports/phase4-writing.json`: E2E, evidence, reviewer rate và scoring gap.
- `evals/reports/phase5-speaking-audio.json`: audio gate và fluency metric checks.
- `evals/reports/phase6-async-jobs.json`: async/idempotency/concurrency checks.
- `evals/reports/phase7-calibration.json`: ablation, threshold, slices và blockers.
- `evals/reports/phase8-rollout-simulation.json`: rollout infrastructure simulation.
- `evals/reports/FAST_SCORE_OPTIMIZATION_2026-09-23.md`: score-only latency,
  background Reviewer/feedback, cache và concurrency verification.

`PASS_DEMO_WITH_SCORING_GAP` chỉ xác nhận pipeline demo hoạt động ổn định;
không xác nhận độ chính xác production khi chưa có human-gold.
