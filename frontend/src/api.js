// 서버 API 호출
import { API_BASE } from "./config.js";

async function request(path, options = {}) {
  const res = await fetch(`${API_BASE}${path}`, {
    headers: { "Content-Type": "application/json" },
    ...options,
  });
  if (!res.ok) throw new Error(`API ${res.status}`);
  return res.json();
}

/** messages: [{ role: "user" | "assistant", content: "..." }] */
export function chat(messages) {
  return request("/chat", { method: "POST", body: JSON.stringify({ messages }) });
}

export function fetchCourses() {
  return request("/courses");
}

export function fetchRpm() {
  return request("/rpm");
}

export function submitGearDrop(payload) {
  return request("/gear-drops", { method: "POST", body: JSON.stringify(payload) });
}
