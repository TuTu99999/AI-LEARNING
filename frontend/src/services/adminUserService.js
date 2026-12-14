import http from "../utils/http.js";
import { DJANGO_BASE_URL } from "../utils/config.js";

export async function listManagedUsers({ page = 1, search = "", status = "ALL", signal } = {}) {
  return (await http.get(`${DJANGO_BASE_URL}/admin/users`, { params: { page, size: 20, search, status }, signal })).data.result;
}
export async function getManagedUser(id, signal) {
  return (await http.get(`${DJANGO_BASE_URL}/admin/users/${id}`, { signal })).data.result;
}
export async function setAccountLock(id, locked, reason) {
  return (await http.patch(`${DJANGO_BASE_URL}/admin/users/${id}/lock`, { locked, reason })).data.result;
}
export async function getAdminOverview(signal) {
  return (await http.get(`${DJANGO_BASE_URL}/admin/overview`, { signal })).data.result;
}
// Retain the existing exam-history selector contract while using the common session client.
export async function getAllUsers(pageNo = 1, pageSize = 20, sortBy = "id") {
  return (await http.get(`${DJANGO_BASE_URL}/users/list`, { params: { pageNo, pageSize, sortBy } })).data;
}
export async function getUserById(id) {
  const detail = await getManagedUser(id);
  return { code: 200, result: { ...detail.user, name: detail.user.fullName } };
}
