# Sổ tay cá nhân

## Hành vi

Sổ tay có ba tab: **Ghi chú**, **Highlight**, **Từ vựng**. Nút mở sổ tay màu xanh dương bo góc, dùng hình sổ trắng; hiển thị trên các màn hình đã đăng nhập và ẩn khi làm bài Reading/Listening/Writing/Speaking. Chạm để mở, kéo để đổi vị trí. Nút không ra ngoài vùng an toàn của màn hình; vị trí được nhớ trên thiết bị và giữ theo tỷ lệ khi đổi kích thước màn hình. Đây là tùy chọn giao diện, độc lập với nội dung sổ tay và lưu lâu dài. Giao diện sổ tay sử dụng danh sách thẻ, tự co nút trên màn hình nhỏ.

| Loại | Tạo và lưu trên máy | Lưu lên tài khoản |
|---|---|---|
| Ghi chú | Viết hoặc sửa; tự lưu sau 350 ms và khi đóng trình soạn | Bấm **Lưu lâu dài** trên thẻ |
| Highlight | Dùng bút trong truyện; tự lưu các đoạn và vị trí vào Room | Bấm **Lưu lâu dài** trên thẻ |
| Từ vựng | Tra nghĩa rồi bấm **Lưu để ôn**; lưu từ, nghĩa, câu ví dụ và giải thích vào Room | Bấm **Lưu lâu dài** trên thẻ |

Tra nghĩa không tự tạo mục từ vựng hoặc tô vàng. Các lời gọi tra nghĩa hiện hữu vẫn sử dụng API tra nghĩa của hệ thống; chúng độc lập với việc lưu nội dung sổ tay lâu dài. Các thẻ ôn và lịch ôn hiện hữu của hệ thống học ngắt quãng không bị xóa hoặc thay đổi. Không đưa lịch ôn vào nội dung sổ tay upload/download.

### Bút tô và bút xóa

Trong truyện, bật bút tô rồi chạm/kéo qua chữ để tô vàng. Bật biểu tượng bút xóa bên cạnh rồi chạm/kéo để bỏ phần tô đi qua; hai công cụ không bật cùng lúc. Tắt công cụ để trở lại tra nghĩa/chọn chữ bình thường.

Nét tô trong truyện và nội dung tab Highlight được ghi cùng một transaction Room. Mở sổ tay từ màn đọc truyện sẽ vào thẳng tab Highlight. Dữ liệu nét tô cũ mới hơn mục sổ tay sẽ được nhập lại; bước tải từ tài khoản không tự đánh dấu bản tải về thành thay đổi cục bộ.

Xóa hết highlight chỉ trên máy sẽ ẩn mục đó. Nếu mục đã có trên tài khoản, giữ một mục chờ cập nhật để người dùng bấm **Lưu lâu dài** gửi trạng thái đã xóa; không tự thay đổi bản tài khoản khi chưa yêu cầu.

Không tự upload khi vừa tạo hoặc sửa mục. Khi người dùng bấm **Lưu lâu dài**, Room lưu một snapshot cần gửi. Nếu mất mạng, WorkManager chờ kết nối rồi gửi snapshot đó. Sửa tiếp sau khi đã bấm lưu không âm thầm upload phần sửa mới: cần bấm **Lưu lâu dài** thêm lần nữa.

**Tải dữ liệu đã lưu** tải các mục của tài khoản đang đăng nhập về Room. Ghép theo ID, không tạo trùng, không đụng lịch ôn. Nội dung đã sửa trên máy được giữ lại. Với mục xung đột, bấm **Kiểm tra bản lưu** rồi chọn giữ bản trên máy hoặc dùng bản tài khoản. Sau khi chọn giữ bản trên máy, bấm **Lưu lâu dài** nếu muốn cập nhật lên tài khoản.

## Trường dữ liệu

| Trường | Ý nghĩa |
|---|---|
| `id` | ID ổn định xuyên thiết bị; UUID cho ghi chú, ID theo truyện cho highlight, UUID từ dạng chuẩn hóa của từ vựng |
| `user_id` | Backend lấy từ phiên đăng nhập; client không được gửi chủ sở hữu tùy ý |
| `title` | Tiêu đề, tối đa 200 ký tự |
| `time` | Thời điểm sửa trên máy; khi lưu lâu dài backend cấp thời gian UTC |
| `type` | `NOTE`, `HIGHLIGHT`, `VOCABULARY` |
| `content` | JSON có `schemaVersion: 1`; tối đa 30.000 ký tự khi upload |
| `version` | Phiên bản của bản đã lưu trên tài khoản để phát hiện xung đột |

`content` của ghi chú: `text`. Highlight: `storyId`, `storyTitle`, `ranges` gồm `start`, `end`, `selectedText` (offset UTF-16 theo văn bản gốc). Từ vựng: `term`, `meaning`, `example`, `explanation`. Không có trường lịch ôn.

Room dùng bảng mã hóa `learning_cache`, `kind=PERSONAL_NOTEBOOK`, khóa `(owner, kind, itemId)`. `owner` phân vùng tài khoản. Dữ liệu upload đang chờ, bản đã gửi và trạng thái xung đột nằm trong payload mã hóa. WorkManager chỉ giữ định danh tài khoản, không giữ nội dung ghi chú hoặc token.

Backend dùng bảng `personal_notebook`: ID nội bộ tự tăng, `user_id`, `client_id` (ID ổn định trả cho client), `type`, `title`, `content`, `time`, `version`. Unique `(user_id, client_id)`. JPA optimistic locking bảo vệ cập nhật đồng thời. Version wire bắt đầu từ 1; phiên bản mới trên máy chưa gửi là 0.

## API

- `GET /api/learning/notebook`: tải dữ liệu tài khoản đã xác thực.
- `PUT /api/learning/notebook`: lưu một mục và trả phiên bản/thời gian đã lưu.
- 401/403: cần đăng nhập; giữ snapshot trên máy, thử lại sau khi đăng nhập.
- 409: có xung đột; giữ nội dung trên máy, yêu cầu chọn phiên bản.
- 400: nội dung không hợp lệ; không ghi vào database.

Gửi lại request có nội dung giống bản đã lưu không tăng phiên bản và không tạo bản sao. Không nhận `user_id` từ request. JSON sai cấu trúc, loại không hợp lệ, vị trí highlight sai, nội dung chứa trường lịch ôn đều bị từ chối.

## Mã nguồn

- Android: `app/src/main/java/com/danghung/elearning/notebook/`.
- Các điểm nối: `HomeActivity`, `StoryReaderFragment`, `LearningCacheDao`.
- Backend: `backend-eng/src/main/java/com/dxh/Elearning/notebook/`.
- SQL tham khảo: `backend-eng/src/main/resources/db/notebook.sql`. Cấu hình local hiện tại dùng Hibernate `ddl-auto=update` để thêm bảng. Backup trước cập nhật/schema vẫn áp dụng.

Các mục đã upload nằm trong MariaDB nên được sao lưu cùng volume Docker theo lịch hiện tại. Các mục chỉ ở Room chưa nằm trong bản backup Docker; muốn tải lại trên máy khác cần bấm **Lưu lâu dài** trước.
