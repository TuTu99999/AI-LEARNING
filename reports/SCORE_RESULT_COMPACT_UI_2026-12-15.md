# Sửa hộp kết quả bị phình nút

- Nguyên nhân: TextView dùng ảnh nền `bg_start_test.webp` với chiều cao `wrap_content`; kích thước tối thiểu của ảnh khiến nút cao hơn dự kiến.
- Thay bằng MaterialButton, không dùng ảnh bitmap làm nền nút. Review xanh dương, Done xanh lá theo yêu cầu.
- Hộp thoại có giới hạn chiều rộng 360dp và khoảng cách với mép màn hình; giới hạn chiều cao theo màn hình, có thể cuộn khi chữ lớn.
- Tiêu đề rút gọn thành Kết quả Writing/Speaking. Bỏ đoạn hướng dẫn tiếng Anh dài; trạng thái điểm tạm tính nằm trong vùng điểm.
- Giữ nguyên luồng Review/Done: dùng được khi Reviewer còn chạy nền; Back như Done; không tự tạo nhận xét khi bấm Done.

Kiểm tra bản cuối: Gradle build thành công; cài đè APK và APK kiểm thử thành công trên emulator-5554, không xóa dữ liệu. ScoreResultDialogTest: **6/6 passed**, gồm kiểm tra nút cao 48–64dp trên chiều rộng 280/360dp và font 1.0/1.6, chữ không cắt, màu Done xanh lá và các thao tác trước đó. Ảnh từ kiểm thử: `reports/score-result-compact.png`, đã xem lại trực tiếp.

Sổ tay: đã kiểm tra lại NotebookStore dùng LearningCache.database(), lưu nhóm PERSONAL_NOTEBOOK trong learning-cache.db. Room mở qua SQLCipher SupportOpenHelperFactory; passphrase ngẫu nhiên 32 byte được bọc bằng AES-256-GCM, khóa bọc nằm trong Android Keystore. Cơ chế này áp dụng cho DB cục bộ Android, không đồng nghĩa mã hóa đầu cuối bản lưu trên backend.
