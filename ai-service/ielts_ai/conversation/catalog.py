VERSION = "conversation-2026-11-26.1"
LEVELS = {
    "EASY": "Use A1-A2 English, short sentences, one question at a time and patient assistance.",
    "MEDIUM": "Use B1 English, natural follow-up questions and ask for reasons and choices.",
    "HARD": "Use B2 English. Add one realistic complication and invite negotiation or justification.",
}
SCENARIOS = [
    {"id": "cafe", "title": "Ở quán cà phê", "role": "café staff", "description": "Gọi đồ uống, tùy chỉnh và hỏi giá.",
     "opening": "Hi! Welcome to our café. What would you like to order?",
     "objectives": [{"id": "order", "label": "Gọi một đồ uống"}, {"id": "customize", "label": "Nêu một yêu cầu riêng"}, {"id": "price", "label": "Hỏi giá hoặc thanh toán"}]},
    {"id": "directions", "title": "Hỏi đường", "role": "a helpful local resident", "description": "Hỏi đường đến nhà ga và xác nhận cách đi.",
     "opening": "Hi there! You look a little lost. Where would you like to go?",
     "objectives": [{"id": "destination", "label": "Nêu nơi muốn đến"}, {"id": "route", "label": "Hỏi cách đi"}, {"id": "confirm", "label": "Xác nhận lại hướng hoặc thời gian"}]},
    {"id": "hotel", "title": "Nhận phòng khách sạn", "role": "hotel receptionist", "description": "Nhận phòng, hỏi dịch vụ và giải quyết một vấn đề.",
     "opening": "Good afternoon! Welcome to Riverside Hotel. How can I help you?",
     "objectives": [{"id": "checkin", "label": "Yêu cầu nhận phòng"}, {"id": "service", "label": "Hỏi về dịch vụ"}, {"id": "problem", "label": "Nêu vấn đề và yêu cầu hỗ trợ"}]},
    {"id": "shopping", "title": "Mua sắm", "role": "shop assistant", "description": "Tìm sản phẩm, so sánh và hỏi chính sách đổi hàng.",
     "opening": "Hello! Welcome to our shop. Are you looking for anything in particular?",
     "objectives": [{"id": "product", "label": "Nêu sản phẩm muốn mua"}, {"id": "compare", "label": "Hỏi hoặc so sánh hai lựa chọn"}, {"id": "returns", "label": "Hỏi chính sách đổi hàng"}]},
    {"id": "interview", "title": "Phỏng vấn công việc", "role": "a friendly job interviewer", "description": "Giới thiệu bản thân, kể kinh nghiệm và trả lời câu hỏi tiếp.",
     "opening": "Hello, and thank you for coming today. Could you tell me a little about yourself?",
     "objectives": [{"id": "intro", "label": "Giới thiệu bản thân"}, {"id": "experience", "label": "Nêu kinh nghiệm hoặc kỹ năng"}, {"id": "reason", "label": "Giải thích lý do phù hợp với công việc"}]},
]


def scenario(identifier):
    return next((item for item in SCENARIOS if item["id"] == identifier), None)
