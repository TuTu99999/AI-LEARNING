# IELTS Practice - AI Scoring

Ứng dụng web giúp luyện thi IELTS Speaking & Writing với AI chấm điểm tự động theo tiêu chí IELTS chính thức.

---

## 🎯 Tính năng

### 🎤 IELTS Speaking
- **3 phần thi đầy đủ**: Part 1 (Interview), Part 2 (Long Turn), Part 3 (Discussion)
- **5 bộ đề hoàn chỉnh**: Travel, Technology, Work, Environment, Culture
- **Ghi âm trực tiếp** trên web với timer và audio wave
- **Transcription miễn phí**: Dùng faster-whisper (local model) - không cần API key ✨
### ✍️ IELTS Writing
- **5 bộ đề hoàn chỉnh** với hình ảnh biểu đồ/bảng/sơ đồ cho Task 1
- **Editor thông minh** với đếm từ real-time và timer
- **AI chấm điểm** theo 4 tiêu chí: Task Achievement, Coherence & Cohesion, Lexical Resource, Grammatical Range
- **Feedback chi tiết** bằng tiếng Việt với gợi ý cải thiện

### 🤖 AI Scoring
- **Transcription**: faster-whisper (local) - MIỄN PHÍ, chạy offline ✨
- **AI Grading**: OpenAI GPT-4 hoặc Google Gemini (cần API key)
- Band score (0-9) và feedback chi tiết
- Phân tích điểm mạnh và hướng cải thiện

---

## 📋 Yêu cầu hệ thống

- Python 3.8+
- OpenAI API key hoặc Gemini API key (chỉ cho AI grading - transcription miễn phí)
- Trình duyệt hỗ trợ MediaRecorder API (Chrome, Firefox, Edge)

---

## 🚀 Cài đặt

### Phương án 1: Chạy với Docker (Khuyên dùng) 🐳

#### Yêu cầu:
- Docker Desktop hoặc Docker Engine
- Docker Compose

#### Các bước:

**1. Clone project**
```bash
git clone https://github.com/tain03/IELTSensei.git
cd IELTSensei
```

**2. Tạo file `.env`**
```bash
# Tạo file .env
echo "OPENAI_API_KEY=sk-your-api-key-here" > .env
```

Hoặc tạo thủ công file `.env` với nội dung:
```env
OPENAI_API_KEY=sk-your-api-key-here
```

💡 Lấy API key tại: https://platform.openai.com/account/api-keys

**3. Build và chạy**

**Linux/Mac:**
```bash
chmod +x docker-run.sh
./docker-run.sh
```

**Windows:**
```bash
docker-run.bat
```

**Hoặc dùng docker-compose trực tiếp:**
```bash
docker-compose up -d
```
**4. Truy cập ứng dụng**

Mở browser: **http://localhost:5000**

**Các lệnh Docker hữu ích:**
```bash
# Xem logs
docker-compose logs -f

# Dừng app
docker-compose down

# Rebuild (sau khi sửa code)
docker-compose up -d --build

# Xem status
docker-compose ps
```

---

### Phương án 2: Chạy trực tiếp (Development)

#### Yêu cầu:
- Python 3.8+

#### Các bước:

**1. Clone project**
```bash
cd IELTSensei
```

**2. Cài đặt dependencies**
```bash
pip install -r requirements.txt
```

**3. Cấu hình API key**

Tạo file `.env` trong thư mục project:
```env
OPENAI_API_KEY=sk-your-api-key-here
```

**4. Chạy ứng dụng**
```bash
python app.py
```

Ứng dụng sẽ chạy tại: **http://localhost:5000**

---

## 📖 Cách sử dụng


Mở http://localhost:5000 để chọn Speaking hoặc Writing.

2. **Chọn Part** (Part 1, 2, hoặc 3) - có thể chọn tự do
3. **Ghi âm câu trả lời**:
   - Part 2: Nói 2 phút về topic (có 1 phút chuẩn bị)
4. **Chấm điểm Part** sau khi hoàn thành
5. Xem **band score** và feedback chi tiết

### ✍️ Writing Practice

1. **Chọn bộ đề** từ dropdown (5 bộ đề)
2. **Chọn Task** (Task 1 hoặc Task 2)
3. **Đọc đề bài**:
   - Task 1: Xem hình ảnh biểu đồ/bảng/sơ đồ
   - Task 2: Đọc topic và yêu cầu
4. **Bắt đầu viết** (timer sẽ tự động chạy)
5. Viết đủ số từ tối thiểu (150 hoặc 250)
6. **Chấm điểm Task** khi hoàn thành
7. Xem **band score** và feedback chi tiết

---


```
project/
├── app.py                      # Flask backend
├── templates/
│   ├── home.html              # Trang chủ
│   ├── speaking.html          # Trang Speaking
├── static/
│   ├── common.css             # CSS chung
│   ├── speaking.js            # Logic Speaking
│   ├── writing.js             # Logic Writing
│           ├── test2_task1.jpg
│           ├── test3_task1.jpg

---

- **Frontend**: HTML, CSS, JavaScript (Vanilla)
  - faster-whisper / CTranslate2 (local Speech-to-Text, CPU int8)
  - GPT-4 (Evaluation & Scoring)
- **Audio**: MediaRecorder API

---

### Speaking Tests
1. **Travel & Journey** - Home & Accommodation, Memorable Journey
2. **Technology & Learning** - Technology Usage, Useful Skill
3. **Work & Career** - Work/Studies, Inspiring Person
4. **Environment & Nature** - Nature Places, Environmental Issues
5. **Culture & Entertainment** - Music, Movies & TV Shows

### Writing Tests
1. **Education & Technology** - Household chart, Technology debate
2. **Environment & Society** - Water system, Environmental actions
3. **Work & Career** - Employment table, Success factors
4. **Health & Lifestyle** - Meat consumption, Life expectancy
---

## 💰 Chi phí API

- **Writing**: ~$0.05-0.15 (tùy độ dài bài viết)

---

- Cần cho phép quyền truy cập microphone
- Trình duyệt cần hỗ trợ MediaRecorder API
- Task 2 yêu cầu ít nhất 250 từ
- Timer chỉ mang tính tham khảo

### Hình ảnh Writing Task 1


## 🐛 Troubleshooting

### Docker

**"Cannot connect to Docker daemon"**
- Đảm bảo Docker Desktop đang chạy
- Linux: `sudo systemctl start docker`

**"Port 5000 already in use"**
```bash
# Dừng container đang chạy
docker-compose down

# Hoặc thay đổi port trong docker-compose.yml
ports:
  - "8000:5000"  # Thay 5000 thành 8000

**"OPENAI_API_KEY not found" trong Docker**
- Kiểm tra file `.env` có trong thư mục project

- Kiểm tra file `.env` đã tạo chưa
- Đảm bảo API key đúng format: `OPENAI_API_KEY=sk-...`

- Hard refresh: `Ctrl + F5` (Windows) hoặc `Cmd + Shift + R` (Mac)

---

## 🔒 Bảo mật

- API key là riêng tư, không chia sẻ
- Audio recordings không được lưu trên server
- Tất cả xử lý là tạm thời trong memory


1. **Fluency and Coherence** (0-9)
2. **Lexical Resource** (0-9)
3. **Grammatical Range and Accuracy** (0-9)
4. **Pronunciation** (0-9)

### Writing (4 tiêu chí)
1. **Task Achievement/Response** (0-9)
2. **Coherence and Cohesion** (0-9)
3. **Lexical Resource** (0-9)

**Overall Band** = Trung bình 4 tiêu chí, làm tròn đến 0.5

---

## 🌟 Tính năng nổi bật

- ✅ Giao diện đẹp, hiện đại, responsive
- ✅ Navigation dễ dàng giữa Speaking và Writing
- ✅ Feedback chi tiết bằng tiếng Việt
- ✅ Band score chính xác theo IELTS standards
- ✅ Hướng cải thiện cụ thể và actionable

---

## 🔜 Roadmap

- [ ] Lưu lịch sử bài test vào database
- [ ] User authentication & accounts
- [ ] Progress tracking dashboard
- [ ] Export kết quả PDF
- [ ] Thêm Reading và Listening modules
- [ ] Mobile app version
- [ ] Vocabulary & grammar suggestions
- [ ] Sample answers & model responses

---

## 📄 License

MIT License - Free to use and modify

---

Contributions are welcome! Feel free to:
- Report bugs
- Suggest features
- Submit pull requests

---

## 💬 Support

Nếu gặp vấn đề:
1. Kiểm tra phần **Troubleshooting** ở trên
2. Xem Console log (F12 trong browser)
3. Check terminal output của Flask
4. Tạo issue trên GitHub

---

**Made with ❤️ for IELTS learners**

🎯 **Tổng cộng: 25+ bài test** (Speaking: 15 variations, Writing: 10 variations)

**Version**: 2.0  
**Updated**: October 2025
