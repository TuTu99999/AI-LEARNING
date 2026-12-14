# Luyện giao tiếp AI

Tính năng Android trong **Learn → Luyện giao tiếp AI**. Năm tình huống: quán cà phê, hỏi đường, khách sạn, mua sắm, phỏng vấn; ba mức EASY/MEDIUM/HARD. Đây là luyện giao tiếp theo nhiệm vụ, không quy đổi điểm IELTS.

## Luồng

1. Chọn tình huống, trình độ, xem nhiệm vụ và bắt đầu.
2. Bot mở đầu; Android TTS đọc tiếng Anh. Có phụ đề, nghe lại và tốc độ chậm.
3. Bấm mic, nói và bấm dừng để gửi. Bản thu từ 0,5 đến 60 giây; quá ngắn, im lặng hoặc không giải mã được bị từ chối. Có ô bàn phím dự phòng.
4. Android gửi qua backend; AI service chạy ASR nhanh riêng, Conversation Agent trả 1–3 câu. Không chạy pipeline chấm IELTS/phát âm mỗi lượt.
5. Gợi ý, nói dễ hơn, sửa câu theo lượt và luyện lại là các hành động riêng. Gợi ý không được coi là bằng chứng hoàn thành nhiệm vụ.
6. Kết thúc gọi Coach: tối đa hai điểm tốt, ba chỉnh sửa và bốn từ/cụm từ. Mỗi chỉnh sửa có câu gốc và ID lượt; bằng chứng sai bị từ chối.
7. Nói lại/nhập lại câu đã chọn lưu một event liên kết lượt gốc, giữ bản gốc. Coach so sánh ý và cách diễn đạt. Không tuyên bố đánh giá phát âm từ transcript.
8. Từ gợi ý chỉ vào Room khi user chọn lưu; muốn lưu lâu dài tiếp tục theo cơ chế Sổ tay hiện có.
9. Xem lại phiên ở lịch sử trong màn này. Room mã hóa cache catalog, danh sách tóm tắt và các phiên đã mở; mất mạng chỉ đọc bản đã cache, hội thoại mới cần mạng.

## Phân chia trách nhiệm

- Android: ConversationDialog/ConversationVM/ConversationAvatar trong `easyenglish-android/app/src/main/java/com/danghung/elearning/conversation/`. StateFlow, lifecycle, Retrofit suspend, MediaRecorder dùng lại, Android TTS, mascot Canvas + ValueAnimator. Dừng thu và TTS khi app xuống nền. TTS cần engine/giọng tiếng Anh của thiết bị; có hướng dẫn cài giọng và phụ đề dự phòng.
- Java: `backend-eng/src/main/java/com/dxh/Elearning/conversation/`. Auth JWT hiện có, lấy owner từ phiên, chống gửi trùng bằng request ID + fingerprint. Claim DB ngắn, không giữ transaction khi ASR/LLM. Lease 300 giây để hồi phục call bị ngắt; token claim ngăn kết quả cũ ghi đè lượt mới. Tối đa 10 lượt TURN và 60 event/phiên. Lịch sử trả tối đa 50 bản tóm tắt.
- Python: `ai-service/ielts_ai/conversation/`, `routes/conversation.py`. API internal chỉ loopback; LLM dùng guardrails và provider/fallback hiện có, timeout riêng 20 giây mỗi provider call, tối đa một lần repair JSON. Schema Pydantic kiểm tra bằng chứng nhiệm vụ/Coach. ASR dùng faster-whisper/CTranslate2 hiện có; giải mã audio dừng ở 60 giây, không chạy phân tích âm vị nặng.

## API backend (đều cần đăng nhập)

- GET `/api/learning/conversations/catalog`: tình huống, mức và version.
- POST `/api/learning/conversations`: `{requestId: UUID, scenarioId, level}`; tạo idempotent.
- GET `/api/learning/conversations`: lịch sử tóm tắt của tài khoản.
- GET `/api/learning/conversations/{id}`: phiên đầy đủ, kiểm tra chủ sở hữu.
- POST `/{id}/actions`: `{requestId, action, text, targetId}`. Action: TURN/HINT/REPHRASE/COACH/FINISH/RETRY.
- POST `/{id}/audio`: multipart `request` (JSON) và `audio`. Chỉ TURN/RETRY nhận audio.

Gửi lại đúng request không tạo lượt thứ hai. Dùng lại ID với nội dung khác trả 409; cùng phiên đang xử lý trả 409; phiên khác tài khoản trả 404. Lỗi mạng/provider giữ lượt đã có, UI có Thử lại. API keys không xuống Android.

## Dữ liệu và backup

Bảng `conversation_sessions` gồm id UUID, userId, scenarioId, level, status, events JSON, objectives JSON, activeRequest, leaseUntil, createdAt, updatedAt và optimistic version. Event gồm ID, action, transcript, reply, targetId, fingerprint, JSON kết quả, timing và thời gian. Bản đầu dùng một aggregate phiên giới hạn kích thước, chưa tách ba bảng để tránh phức tạp transaction. Audio chỉ dùng tạm cho request/retry rồi xóa; không lưu audio dài hạn trên backend. Dữ liệu phiên trong MariaDB được backup cùng volume theo lịch hiện có. Backup trước triển khai: `backups/pre-update/20261126-002221-8f3aa9`.

## Kiểm thử và giới hạn đánh giá

- `ai-service/tests/test_conversation*.py`: schema, 45 nhánh cấu hình, evidence, injection, audio hỏng/im lặng/ngắn/dài, repair giới hạn.
- `backend-eng/.../ConversationServiceTest.java`: owner, idempotency, concurrent claim, lease, failed provider/audio, kết thúc và retry.
- `reports/test_conversation_live.py --matrix`: provider thật, full luồng và 45 ca synthetic. Ghi cả lần lỗi tạm thời và retry; không coi đây là human-rated benchmark.
- `reports/test_conversation_load.py`: 10 user đồng thời, một container/Python bốn threads; đo text → agent → DB, không bao gồm ASR/TTS, không phải test load balancer.
- `reports/test_conversation_android.py`: Learn, UI hội thoại, Coach, audio retry, mic thu ngắn, tổng kết, responsive 320dp; tài khoản QA riêng, khôi phục auth sau test.

Không có ASR fine-tune hoặc LLM train mới. Không cam kết độ trễ cố định. Không có continuous listening/full duplex, streaming speech-to-speech, phân tích phát âm trong Coach hoặc triển khai giao diện web trong phạm vi bản Android này. Khả năng nghe phụ thuộc micro và chất lượng audio; bộ đánh giá dùng audio TTS giả lập cần bổ sung giọng người thật trước khi tuyên bố chất lượng nhận diện ngoài thực tế.
