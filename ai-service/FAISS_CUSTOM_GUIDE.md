# Tùy chỉnh dữ liệu FAISS

Service dùng ba index độc lập:

| Prefix | Nội dung | Có nhãn điểm? |
|---|---|---|
| `faiss_writing` | Bài Writing mẫu | Có |
| `faiss_speaking` | Câu trả lời Speaking mẫu | Có |
| `faiss_speaking_questions` | Câu hỏi theo topic/part | Không |

Không trộn question bank vào scored anchors vì câu hỏi không có band score.

## Nguồn dữ liệu

### Scored anchors

Sửa `rag_examples.json`:

```json
{
  "speaking": [
    {
      "text": "Candidate answer...",
      "evaluation": {
        "overall_band": 6.5,
        "criteria_scores": {
          "fluency_coherence": 6.5,
          "lexical_resource": 6.5,
          "grammatical_range_accuracy": 6.0,
          "pronunciation": 6.5
        }
      },
      "metadata": {"type": "speaking", "part": "part1", "band": 6.5}
    }
  ],
  "writing": []
}
```

Mỗi item bắt buộc có `text`, `evaluation` và `metadata`. Chỉ dùng band đã được
người có chuyên môn duyệt; dữ liệu tự sinh không nên được coi là golden anchor.

### Speaking question bank

Sửa `speaking_question_bank.json`. Mỗi topic có `part1`, `part2`, `part3` và
metadata topic. `question_count` phải bằng tổng số prompt thực tế.

## Rebuild index

Rebuild toàn bộ qua API khi service đang chạy:

```powershell
Invoke-RestMethod http://127.0.0.1:5000/api/admin/reload-examples -Method Post
```

Hoặc rebuild riêng question bank:

```powershell
.\venv\Scripts\python.exe scripts\build_speaking_question_index.py
```

Không cần xóa thủ công index cũ. Manifest lưu format version, embedding backend,
model, dimension, metric và corpus hash. Service tự rebuild nếu một trong các
giá trị này không còn khớp.

## Kiểm tra retrieval

```powershell
$body = @{
  type = "writing"
  query = "advantages and disadvantages of technology in education"
  k = 3
} | ConvertTo-Json

Invoke-RestMethod `
  http://127.0.0.1:5000/api/examples/search `
  -Method Post `
  -ContentType "application/json" `
  -Body $body
```

Speaking questions:

```powershell
Invoke-RestMethod "http://127.0.0.1:5000/api/speaking/questions/search?q=accommodation&part=part1&k=5"
```

## Cấu hình embedding

```env
EMBEDDING_MODEL=sentence-transformers/all-MiniLM-L6-v2
EMBEDDING_DIMENSION=384
EMBEDDING_BATCH_SIZE=64
EMBEDDING_THREADS=4
```

Backend embedding nằm tại `ielts_ai/embedding.py`; persistence/search nằm tại
`ielts_ai/vector_store.py`. Runtime dùng FastEmbed/ONNX, không dùng PyTorch.
