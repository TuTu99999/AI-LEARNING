import http from "../utils/http.js";
import { DJANGO_BASE_URL } from "../utils/config.js";
export async function learningRequest(method, path, data, signal) {
  return (await http.request({ method, url: `${DJANGO_BASE_URL}${path}`, data, signal, timeout: 120000 })).data.result;
}
