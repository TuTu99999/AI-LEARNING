# Speaking Detail và giao diện nhận xét — 14/12/2026

## Thay đổi

- Speaking IELTS: mỗi Part có câu hỏi, bản chép lời và nhận xét ngay bên dưới. Nhận xét chia theo Fluency & Coherence, Lexical Resource, Grammatical Range & Accuracy và Pronunciation.
- Điểm và bốn điểm tiêu chí vẫn đánh giá toàn phiên; không tạo điểm riêng cho từng Part.
- Feedback Agent trả thêm `feedback.part_feedback`, kiểm tra đủ và không trùng Part, đủ bốn tiêu chí. Bằng chứng phát âm được lấy đúng audio của Part tương ứng, không gán điểm toàn phiên thành điểm Part.
- Ẩn nút yêu cầu trong lúc gửi/QUEUED/GENERATING và khi COMPLETED; hiển thị tiến trình. FAILED cho phép thử lại. Khôi phục thao tác khi gửi lỗi và tránh kết quả GET cũ làm hiện lại nút sau POST đã được chấp nhận.
- Hội thoại AI: khi kết thúc, mở thẳng phần nhận xét; có nút xem lại toàn bộ hội thoại. Ẩn vùng mascot/mic đã vô hiệu hóa; chọn luyện lại thì hiện mic và vẫn giữ bản nói cũ.
- Writing: Task và AI Band thành hai nhãn gọn, tự xuống hàng khi màn hình hẹp hoặc chữ lớn; bỏ nền đỏ kéo dài, dùng xanh dương/xanh ngọc. Đề bài dùng chữ thường dễ đọc.

## Kiểm tra

- Android unit tests: 68 passed, 0 failures/errors.
- Android emulator instrumentation: 5 passed. Kiểm tra thứ tự bài nói/nhận xét riêng từng Part, nhãn Writing trên màn hình 280dp và font 1.6x, căn lề/đoạn dài của Detail bốn kỹ năng, mở nhận xét hội thoại trước và chuyển qua hội thoại/luyện lại.
- Python: 23 passed cho feedback/phonetic/Writing compatibility; 11 passed cho hàng đợi, yêu cầu trùng và lỗi Reviewer.
- Một lượt LLM thật trong Docker qua cấu hình hiện có, dùng transcript + audio features của bộ mẫu Mock 1 band 6.0: nhận đủ 3 Part × 4 tiêu chí, khoảng 34.53 giây. Đây là thời gian tạo nhận xét của một lượt thử, không phải thời gian chấm điểm hoặc cam kết độ trễ.
- AI service sau cập nhật: healthy. Android được cài đè bằng `install -r`, không gỡ ứng dụng hoặc xóa dữ liệu.

## Giới hạn và dữ liệu cũ

- Bài đã hoàn tất nhận xét từ bản trước chưa có `part_feedback`: vẫn hiển thị nhận xét toàn phiên ở cuối trang, có chỉ dẫn trong từng Part. Không tự gọi AI để viết lại nhận xét cũ. Nhận xét được tạo mới sau cập nhật có dữ liệu riêng từng Part.
- Kiểm thử hiển thị dùng dữ liệu giả lập trong bộ nhớ, không thay đổi bài làm của người dùng. Lượt gọi AI thật dùng bộ audio mẫu của dự án và không ghi thành bài thi người dùng.
- Không thay đổi thuật toán hoặc điểm Speaking/Writing.

## Bản sao lưu trước cập nhật

`backups/pre-update/20261214-234058-4c5b1f` — snapshot nhất quán, kiểm tra archive và SHA-256 thành công. Giữ nguyên volume dữ liệu Docker khi cập nhật.

## Tệp liên quan

- `easyenglish-android/app/src/main/java/com/danghung/elearning/view/fragment/SpeakingHistoryFragment.kt`
- `easyenglish-android/app/src/main/java/com/danghung/elearning/evaluation/SpeakingPartCard.kt`
- `easyenglish-android/app/src/main/java/com/danghung/elearning/conversation/ConversationDialog.kt`
- `ai-service/ielts_ai/agents/feedback.py`
- `docker/speaking-feedback-update.Dockerfile`
- `reports/speaking-part-feedback-live-result.json` — kết quả thật của bộ mẫu.
