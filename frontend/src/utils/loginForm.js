export function loginValidation(username, password) {
  const errors = {};
  if (!username.trim()) errors.username = "Nhập tên đăng nhập hoặc email của bạn.";
  if (!password) errors.password = "Nhập mật khẩu của bạn.";
  return errors;
}

export function loginNotice(search) {
  const query = new URLSearchParams(search);
  const legacy = query.get("alert")?.trim();
  if (query.get("reason") === "required" || legacy === "Please create your free account or sign in to proceed.") {
    return { text: "Đăng nhập để tiếp tục học và xem dữ liệu của bạn.", tone: "info" };
  }
  if (legacy === "Password Reset Successful, Please Login Now") {
    return { text: "Đã đặt lại mật khẩu. Bạn có thể đăng nhập bằng mật khẩu mới.", tone: "success" };
  }
  return null;
}

export function loginErrorText(message) {
  const translations = {
    "Invalid username or password": "Tên đăng nhập hoặc mật khẩu chưa đúng. Hãy thử lại.",
    "Unauthenticated": "Phiên đăng nhập không hợp lệ. Hãy đăng nhập lại.",
    "User not existed": "Tên đăng nhập hoặc mật khẩu chưa đúng. Hãy thử lại.",
    "Account not verified. Please check your email to verify your account.": "Tài khoản chưa được xác minh. Hãy kiểm tra email của bạn.",
    "Too many requests. Please try again in 5 minutes.": "Bạn đã thử quá nhiều lần. Vui lòng thử lại sau 5 phút.",
    "Invalid two-factor authentication code": "Mã xác thực chưa đúng. Hãy kiểm tra và thử lại.",
    "Network Error": "Chưa kết nối được máy chủ. Kiểm tra mạng rồi thử lại nhé.",
    "Cannot connect to the server.": "Chưa kết nối được máy chủ. Hãy thử lại.",
  };
  if (!message) return "";
  return translations[message] || (/^Request failed with status code 5|timeout|ECONN/i.test(message) ? "Máy chủ đang bận. Vui lòng thử lại sau." : message);
}
