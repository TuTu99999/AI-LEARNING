# Hướng dẫn chạy AI service

Service chấm IELTS Writing/Speaking sử dụng:

- FAISS cho vector search.
- FastEmbed + ONNX Runtime cho embedding `all-MiniLM-L6-v2`.
- faster-whisper + CTranslate2 cho speech-to-text.
- LLM OpenAI-compatible được cấu hình trong `.env`.

Runtime không cần PyTorch.

## Cài đặt

```powershell
cd "E:\Android nâng cao\ai-service"
py -3.12 -m venv .venv
.\.venv\Scripts\python.exe -m pip install -r requirements_rag.txt
if (!(Test-Path .env)) { Copy-Item .env.example .env }
```

Điền provider LLM trong `.env`:

```env
OPENAI_API_KEY=your_key
OPENAI_BASE_URL=https://your-provider.example/v1
OPENAI_MODEL=your-model
```

Không commit API key thật vào Git.

## Chạy

```powershell
cd "E:\Android nâng cao\ai-service"
.\run.ps1
```

Lần chạy đầu có thể cần tải model và rebuild index không tương thích. Mặc định
service prewarm embedding và Whisper khi khởi động; có thể tắt bằng
`AI_PREWARM_EMBEDDING=false` và `AI_PREWARM_SPEECH=false` trong `.env`.
Model Whisper được cache ở `models/whisper`, tránh tải lại khi khởi động.
Giữ ràng buộc `av<19` trong requirements để tương thích faster-whisper 1.2.x.

Backend mới chạy từ thư mục `backend-eng` bằng `.\run.ps1` (JDK 17/21).
Script bật Redis qua Docker Compose; cần mở Docker Desktop và MySQL trước.
Web chạy từ thư mục `frontend` bằng `npm.cmd run dev`, dùng backend cổng 8081.
Android emulator dùng `http://10.0.2.2:8081/api/`; web dùng
`http://localhost:8081/api`. Nếu `.env` trỏ đến 9Router local, cần bật 9Router.

## Kiểm tra

```powershell
Invoke-RestMethod http://127.0.0.1:5000/api/health
Invoke-RestMethod "http://127.0.0.1:5000/api/speaking/questions/search?q=home&part=part1&k=3"
```

Health response phải có:

```json
{
  "status": "healthy",
  "embedding_backend": "fastembed-onnx",
  "asr_backend": "faster-whisper / CTranslate2"
}
```

Chạy test không gọi LLM thật:

```powershell
.\venv\Scripts\python.exe -m unittest discover -s tests -v
```

## Endpoint

| Method | Endpoint | Chức năng |
|---|---|---|
| GET | `/api/health` | Trạng thái và runtime metadata |
| GET | `/api/speaking/questions/search` | Tìm câu hỏi Speaking |
| POST | `/api/speaking/transcribe` | Audio sang transcript |
| POST | `/api/speaking/evaluate` | Chấm Speaking |
| POST | `/api/writing/evaluate` | Chấm Writing |
| POST | `/api/examples/add` | Thêm anchor vào index |
| POST | `/api/examples/search` | Kiểm tra semantic search |
| POST | `/api/admin/reload-examples` | Rebuild toàn bộ index |
| GET | `/api/admin/rag-examples` | Xem anchor đang dùng |
| GET | `/api/admin/examples/stats` | Thống kê anchor |

## Cấu trúc code

```text
api_service_rag.py          entrypoint
ielts_ai/app.py             Flask app factory
ielts_ai/config.py          cấu hình từ .env
ielts_ai/embedding.py       FastEmbed/ONNX lazy loader
ielts_ai/vector_store.py    FAISS persistence và search
ielts_ai/transcription.py   faster-whisper lazy loader
ielts_ai/llm.py             OpenAI-compatible client
ielts_ai/prompts.py         prompt versioned
ielts_ai/scoring.py         validate và tính band bằng code
ielts_ai/routes/            route theo domain
```

Đổi port bằng `AI_SERVICE_PORT` trong `.env`. Dừng service bằng `Ctrl+C`.
