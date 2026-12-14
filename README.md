# EasyEnglish · AI Learning

Ứng dụng luyện tiếng Anh gồm Android, web, Spring Boot backend và AI service. Đây là bộ mã nguồn hiện tại của dự án, gom trong một repository.

## Thành phần

| Thư mục | Nội dung |
| --- | --- |
| `easyenglish-android/` | App Android đang dùng, Kotlin/Java, Room + SQLCipher, Android Keystore |
| `frontend/` | Web React/Vite, trang học và quản trị |
| `backend-eng/` | Backend Spring Boot, tài khoản, MFA, bài thi, học tập và sổ tay |
| `ai-service/` | Flask, Hybrid RAG (FAISS + BM25 + RRF), chấm Writing/Speaking, hội thoại AI và guardrails |
| `docker/` | Cấu hình đóng gói, schema + dữ liệu đề mẫu, backup và khởi tạo dịch vụ |

Các chức năng có trong mã nguồn: mock IELTS bốn kỹ năng, chấm Writing/Speaking và Review theo yêu cầu, đọc song ngữ, bút highlight, tra nghĩa, sổ tay, ôn từ vựng ngắt quãng, nghe chép chính tả, luyện hội thoại AI trên Android, quản trị tài nguyên/người dùng trên web. Điểm AI là điểm ước tính, không phải chứng nhận IELTS.

## Chạy bộ dịch vụ bằng Docker

Yêu cầu: Docker Engine/Docker Desktop đang chạy, Python 3.12 để chuẩn bị model lần đầu, kết nối Internet để tải thư viện/model và gọi provider.

### 1. Chuẩn bị model lần đầu

Model nhị phân và cache không được commit. Từ thư mục repository, PowerShell:

```powershell
python -m venv ai-service/.venv
./ai-service/.venv/Scripts/python.exe -m pip install -r ai-service/requirements_rag.txt
./ai-service/.venv/Scripts/python.exe ai-service/scripts/prepare_models.py
```

Lệnh tải MiniLM ONNX, faster-whisper base và model pronunciation được ghim phiên bản trong `setup_pronunciation.py`. Kiểm tra mà không tải lại:

```powershell
./ai-service/.venv/Scripts/python.exe ai-service/scripts/prepare_models.py --check
```

### 2. Điền cấu hình riêng

```powershell
New-Item -ItemType Directory -Force docker/local/router-seed
Copy-Item docker/runtime.env.example docker/local/runtime.env
```

Điền key/provider của bạn trong `docker/local/runtime.env`. Không commit file này. Cấu hình chat/chấm có thể dùng 9Router; giọng bot OpenAI dùng `OPENAI_TTS_API_KEY` riêng. Tài khoản ChatGPT nối 9Router không mặc nhiên có quyền gọi OpenAI Speech API.

### 3. Build và chạy

```powershell
./run-docker.ps1 -Build
```

Các lần sau dùng `./run-docker.ps1`. Container chứa web, backend, AI, MariaDB, Redis và 9Router. Android chạy riêng trên máy ảo/điện thoại.

| Dịch vụ | Địa chỉ |
| --- | --- |
| Web | http://localhost:8088 |
| Backend | http://localhost:8081/api/ |
| 9Router | http://localhost:20129 |
| Backend từ Android Emulator | http://10.0.2.2:8081/api/ |

Nếu không dùng router seed, cấu hình provider của bạn trong 9Router sau khi khởi động. Dữ liệu được giữ ở volume `easyenglish_english-data`. Dừng và giữ dữ liệu: `docker compose down`.

## Android

Mở `easyenglish-android/` trong Android Studio; dùng JDK 17+, Android SDK 36. Đường dẫn backend nằm trong `app/src/main/java/com/danghung/elearning/api/ApiClient.kt`; đổi sang IP LAN khi dùng điện thoại thật.

```powershell
cd easyenglish-android
./gradlew.bat :app:assembleDebug
```

APK: `app/build/outputs/apk/debug/app-debug.apk`. Cài đè giữ dữ liệu bằng `adb install -r <đường-dẫn-apk>`.

## Kiểm thử

```powershell
# Python: chạy từ ai-service sau khi cài thêm pytest
python -m pytest tests/test_jobs.py tests/test_speaking_part_feedback.py tests/test_pronunciation_feedback.py
# Web: chạy từ frontend
npm ci
npm test
# Backend: chạy từ backend-eng bằng Maven 3.9+, JDK 17
mvn test
# Android: chạy từ easyenglish-android
./gradlew.bat :app:testDebugUnitTest
```

Các bài kiểm thử tích hợp gọi provider cần tự cấu hình key; kiểm thử máy ảo cần thiết bị Android đã kết nối. Audio mẫu trong `ai-service/data/test_cases/` được tạo để kiểm thử, nhãn target band không phải nhãn do giám khảo xác nhận.

## Backup và cấu hình cục bộ

Xem `docker/BACKUP_README.txt`. Có backup trước cập nhật; lịch tùy chọn hằng ngày 21:00, giữ 7 bản ngày và 4 bản tuần. Chỉ cài lịch khi cần, Docker phải hoạt động tại thời điểm chạy.

Không đưa lên repository: API key, `.env` thật, token/thiết lập provider 9Router, database tài khoản/bài làm, bản backup, keystore ký app, AVD, APK, dependency/build cache và model nhị phân. Database được khởi tạo bằng schema và đề thi mẫu trong `docker/`, không dùng bản sao dữ liệu tài khoản trên máy phát triển.

Bản này phục vụ phát triển/demo: cấu hình sẵn HTTP localhost và Android Emulator; kiểm tra bảo mật thiết bị ở `HomeActivity.onResume()` đang được chú thích để thử tính năng. Rà soát các cấu hình này trước khi phát hành thực tế.

## Nguồn dự án và tài nguyên

Được phát triển từ các nhánh Android/backend/web của [danghung38/easyenglish](https://github.com/danghung38/easyenglish) và AI service [danghung38/ai-service](https://github.com/danghung38/ai-service), với các thay đổi hiện tại trong repository này. Giữ các tệp bản quyền/nguồn dữ liệu đi kèm; xem `ai-service/data/licenses/` cho tài nguyên RAG.
