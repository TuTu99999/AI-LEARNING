import http from "../utils/http.js";
import { DJANGO_BASE_URL } from "../utils/config.js";
import { profilePayload } from "../utils/accountForms.js";

export async function getAccount(signal) {
  return (await http.get(`${DJANGO_BASE_URL}/users/myInfo`, { signal })).data.result;
}
export async function updateAccount(draft, signal) {
  const form = new FormData();
  form.append("user", new Blob([JSON.stringify(profilePayload(draft))], { type: "application/json" }));
  return (await http.put(`${DJANGO_BASE_URL}/users`, form, { signal })).data.result;
}
export async function updatePassword(value, signal) {
  await http.post(`${DJANGO_BASE_URL}/users/change-password`, { oldPassword: value.oldPassword, newPassword: value.newPassword }, { signal });
}
