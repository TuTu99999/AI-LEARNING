# Speaking Mock Test 01 — audio dùng để test

15 file WAV, mono PCM 16-bit, 16 kHz. Nội dung khớp đề Speaking Mock 01:
Part 1 về học tập/công việc; Part 2 về một đồ vật hữu ích trong nhà;
Part 3 về thay thế sản phẩm, công nghệ và độ bền.

Các band dưới đây là **mục tiêu thiết kế**, không phải điểm do examiner xác nhận.
Audio dùng Microsoft David Desktop (TTS); thay đổi ngữ pháp, từ vựng, tốc độ và
khoảng dừng không tạo ra phát âm thật của người học ở từng band. Không dùng bộ
này làm human-gold hay bằng chứng hệ thống chấm Pronunciation chính xác.

| Band mục tiêu | Part 1 | Part 2 | Part 3 |
| --- | --- | --- | --- |
| 5.0 | [Audio](mock01_band_5.0_part1.wav) | [Audio](mock01_band_5.0_part2.wav) | [Audio](mock01_band_5.0_part3.wav) |
| 6.0 | [Audio](mock01_band_6.0_part1.wav) | [Audio](mock01_band_6.0_part2.wav) | [Audio](mock01_band_6.0_part3.wav) |
| 7.0 | [Audio](mock01_band_7.0_part1.wav) | [Audio](mock01_band_7.0_part2.wav) | [Audio](mock01_band_7.0_part3.wav) |
| 7.5 | [Audio](mock01_band_7.5_part1.wav) | [Audio](mock01_band_7.5_part2.wav) | [Audio](mock01_band_7.5_part3.wav) |
| 8.0 | [Audio](mock01_band_8.0_part1.wav) | [Audio](mock01_band_8.0_part2.wav) | [Audio](mock01_band_8.0_part3.wav) |

## Test trên app

1. Exams → Test 01 → Speaking → Start.
2. Choose audio file → bộ nhớ thiết bị → Download → SpeakingMock01.
   Nếu Recent/Downloads không hiện file được chép bằng ADB, chọn bộ nhớ thiết bị
   trong menu trái rồi mở thư mục Download.
3. Chọn file Part 1 của band muốn thử, bấm Save Part & Continue.
4. Làm tương tự Part 2. Chọn đúng file Part 3 rồi Submit & Get Score.
5. Điểm hiện trước. Bấm Request Feedback để tạo nhận xét; xem lại ở Learn →
   Test History → View Details. Detail lưu đủ đề và transcript của cả ba part.

Không nộp file chỉ trả lời một câu cho một part có nhiều câu hỏi. Mỗi file Part 1
và Part 3 ở đây đã chứa ba câu trả lời; file Part 2 chứa một bài nói cue card.

`Language estimate (3 criteria)` không phải Speaking overall. Khi Pronunciation
không chấm được, overall là null, UI hiện `--` thay vì giả làm 0. Nếu có
Pronunciation dạng EXPERIMENTAL, overall chỉ là ước lượng thử nghiệm.

## Phân tích âm vị, trọng âm và ngữ điệu

Đã bổ sung phân tích trực tiếp waveform: ONNX nhận dạng IPA, đối chiếu IPA theo
thời gian, đo năng lượng/thời lượng nguyên âm để ước lượng prominence, Praat đo
F0 và hướng cao độ ở cuối đoạn. Khi yêu cầu feedback, nhận xét Pronunciation
hiển thị các số đo và mốc thời gian của từng part. Learn → View Details lưu lại
cùng nhận xét của toàn phiên và transcript của ba part.

Thiết lập model theo [AI_SERVICE_GUIDE.md](../../../AI_SERVICE_GUIDE.md).
Xem dữ liệu chi tiết ở
[ASR Part 1 band mục tiêu 5.0](../../../evals/reports/speaking_mock01/asr/mock01_band_5.0_part1.json),
trường `audio_features.pronunciation_analysis`.
Đây là phân tích **thử nghiệm**, không phải nhãn âm vị/trọng âm do người xác nhận.
Không suy ra độ chính xác phát âm từ band mục tiêu của TTS. Lịch sử chấm cũ
không có phân tích mới; cần upload/nộp lại để lấy các bằng chứng này.

## Tái tạo và đánh giá

Chạy từ thư mục `ai-service`, khi backend/AI service đã chạy:

```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\generate_mock01_speaking_audio.ps1
.\venv\Scripts\python.exe .\scripts\evaluate_mock01_speaking.py --run-id speaking-mock01-manual
.\venv\Scripts\python.exe .\scripts\evaluate_mock01_speaking.py --parts-only --run-id speaking-mock01-manual-parts
.\venv\Scripts\python.exe .\scripts\test_mock01_speaking_backend.py
```

Script đánh giá không gửi tên file hay band mục tiêu cho Examiner. ASR được cache
theo hash audio; mỗi lượt đánh giá nên dùng run-id mới để không nhầm kết quả
idempotent cũ với một lượt gọi model mới.

Nội dung gốc: [speaking_mock_01_samples.json](../speaking_mock_01_samples.json).
Báo cáo: [MOCK01_SPEAKING_EVALUATION_2026-10-08.md](../../../evals/reports/MOCK01_SPEAKING_EVALUATION_2026-10-08.md).
Phần phát âm bổ sung: [MOCK01_SPEAKING_PHONETIC_2026-10-08.md](../../../evals/reports/MOCK01_SPEAKING_PHONETIC_2026-10-08.md).
