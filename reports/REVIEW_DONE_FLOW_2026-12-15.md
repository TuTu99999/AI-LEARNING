# Review / Done cho Writing và Speaking — 15/12/2026

## Luồng người dùng

1. Có điểm thì hiện hai nút **Review** và **Done**.
2. Điểm Speaking còn tạm tính chỉ hiện trạng thái nhỏ; không khóa Done hoặc ẩn Review để chờ Reviewer.
3. **Review:** chuyển sang trang Detail ngay. Trang này gửi yêu cầu nhận xét và hiển thị tiến trình tại chỗ. Người dùng vẫn dùng được nút quay lại.
4. **Done:** về Learn; nếu đang làm full test thì mở lựa chọn tiếp tục kỹ năng kế tiếp. Không gửi yêu cầu nhận xét hoặc tự mở Detail.
5. Nút Back trên hộp kết quả hoạt động như Done. Bấm lặp chỉ xử lý một hành động.
6. Khi đã rời hộp kết quả Speaking, hủy vòng hỏi kết quả trên màn thi và bỏ qua phản hồi đến muộn; không mở lại hộp kết quả. Công việc đánh giá đã được AI service nhận vẫn tiếp tục.

## Thực hiện

- Không đổi thuật toán chấm hoặc điểm.
- Không thay đổi API backend/AI service trong lần sửa này. Speaking vẫn sử dụng hàng đợi Reviewer/feedback hiện có. Writing vẫn sử dụng API feedback hiện có; việc chờ HTTP chạy bất đồng bộ ở Detail, không che màn kết quả bằng lớp loading toàn màn hình.
- Writing Detail đọc lại bài làm sau khi nhận xét hoàn tất, có trạng thái lỗi và nút Review để thử lại.
- Speaking Detail nhận điểm vừa có để hiển thị ngay; dữ liệu lịch sử trả chậm không được ghi đè kết quả job mới hơn.
- Bản APK được build/cài đè bằng `install -r`, không gỡ app hoặc xóa dữ liệu.

## Kiểm thử được thêm

`ScoreResultDialogTest` trên máy ảo:

- Cả Writing/Speaking: Review và Done đều bấm được khi `awaitingFinalScore=true`.
- Reviewer cập nhật điểm không tự gửi yêu cầu feedback.
- Done không gọi feedback; bấm lặp không sinh thêm hành động.
- Review bấm được trước khi Reviewer xong và chỉ kích hoạt một lần.
- Back đóng hộp kết quả như Done.
- Reading/Listening vẫn giữ một nút Done.

Kết quả bản cuối:

- Gradle build thành công.
- 68 unit tests: 0 failures/errors.
- 10 instrumentation tests trên Pixel_7: tất cả qua, gồm 5 test mới của ScoreResultDialogTest và 5 test hồi quy Detail/hội thoại.
- Cả APK và APK kiểm thử cài đè thành công. Không gỡ ứng dụng hoặc xóa dữ liệu.
- Phản hồi thành công và lỗi 500/999 đến sau khi màn Speaking đã bị hủy đều được bỏ qua, tránh mở lại hộp thoại của màn cũ.
