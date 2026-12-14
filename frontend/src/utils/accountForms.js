export function profileDraft(profile) {
  return { fullName: profile.name || profile.fullName || "", dob: (profile.dob || "").replaceAll("/", "-"), gender: profile.gender || "", bandsTarget: profile.bandsTarget == null ? "" : String(profile.bandsTarget) };
}

export function todayInVietnam() {
  return new Intl.DateTimeFormat("sv-SE", { timeZone: "Asia/Ho_Chi_Minh", year: "numeric", month: "2-digit", day: "2-digit" }).format(new Date());
}

export function validateProfile(value, today = todayInVietnam()) {
  const errors = {};
  if (value.fullName.trim().length < 2 || value.fullName.trim().length > 100) errors.fullName = "Họ tên cần từ 2–100 ký tự.";
  const date = new Date(`${value.dob}T00:00:00Z`);
  if (!/^\d{4}-\d{2}-\d{2}$/.test(value.dob) || !Number.isFinite(date.getTime()) || date.toISOString().slice(0, 10) !== value.dob) errors.dob = "Vui lòng chọn ngày sinh hợp lệ.";
  else {
    const age = Number(today.slice(0, 4)) - Number(value.dob.slice(0, 4)) - (today.slice(5) < value.dob.slice(5) ? 1 : 0);
    if (age < 18) errors.dob = "Tài khoản yêu cầu người dùng từ 18 tuổi.";
  }
  if (!["MALE", "FEMALE", "OTHER"].includes(value.gender)) errors.gender = "Vui lòng chọn giới tính.";
  const target = Number(value.bandsTarget);
  if (value.bandsTarget === "" || !Number.isFinite(target) || target < 0 || target > 9 || !Number.isInteger(target * 2)) errors.bandsTarget = "Chọn mục tiêu IELTS từ 0–9, theo bước 0.5 band.";
  return errors;
}

export function profilePayload(value) {
  return { fullName: value.fullName.trim(), dob: value.dob.replaceAll("-", "/"), gender: value.gender, bandsTarget: Number(value.bandsTarget) };
}

export function validatePassword(value) {
  const errors = {};
  if (!value.oldPassword) errors.oldPassword = "Nhập mật khẩu hiện tại.";
  if (value.newPassword.length < 8 || !/[a-z]/.test(value.newPassword) || !/[A-Z]/.test(value.newPassword) || !/\d/.test(value.newPassword) || !/[^A-Za-z0-9\s]/.test(value.newPassword)) errors.newPassword = "Dùng ít nhất 8 ký tự, gồm chữ hoa, chữ thường, số và ký tự đặc biệt.";
  else if (value.newPassword === value.oldPassword) errors.newPassword = "Mật khẩu mới cần khác mật khẩu hiện tại.";
  if (!value.confirmPassword) errors.confirmPassword = "Nhập lại mật khẩu mới.";
  else if (value.confirmPassword !== value.newPassword) errors.confirmPassword = "Mật khẩu nhập lại chưa khớp.";
  return errors;
}

export function accountError(error) {
  const message = error.response?.data?.message;
  if (message === "Old password not match") return "Mật khẩu hiện tại chưa đúng.";
  if (message === "Invalid username or password") return "Thông tin đăng nhập chưa đúng.";
  return message || "Chưa kết nối được. Vui lòng thử lại.";
}
