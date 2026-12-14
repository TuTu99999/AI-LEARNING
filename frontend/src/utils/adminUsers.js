export function hasAdminAccess(user) {
  return (user?.scope || "").split(/\s+/).includes("ROLE_ADMIN");
}

export function accountStatus(user) {
  if (user.locked) return { label: "Đã khóa", tone: "locked" };
  if (!user.verified) return { label: "Chờ xác minh", tone: "pending" };
  return { label: "Hoạt động", tone: "active" };
}

export function canManageAccount(current, target) {
  return hasAdminAccess(current) && target.username !== current.username && !target.roles?.includes("ADMIN");
}
