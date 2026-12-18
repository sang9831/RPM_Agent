// 서버 API 호출
import { API_BASE, CHAT_API_BASE } from "./config.js";
import { accessToken } from "./lib/auth.js";

async function request(path, options = {}, base = API_BASE) {
  const res = await fetch(`${base}${path}`, {
    ...options,
    headers: { "Content-Type": "application/json", ...options.headers },
  });
  if (!res.ok) throw Object.assign(new Error(`API ${res.status}`), { status: res.status });
  return res.status === 204 ? null : res.json();
}

/** 로그인이 필요한 요청 (#122): Supabase 로그인 토큰을 붙임 */
async function authed(path, options = {}, base = API_BASE) {
  const token = await accessToken();
  return request(path, { ...options, headers: { ...(token && { Authorization: `Bearer ${token}` }) } }, base);
}

/** 로그인한 사용자 { id, email, admin } */
export function fetchMe() {
  return authed("/me");
}

/**
 * messages: [{ role: "user" | "assistant", content: "..." }]
 *
 * /chat/stream (SSE, #24): 도구를 부를 때마다 onTool(도구 이름), 끝나면 AgentResult를 돌려줌.
 * POST라 EventSource 대신 fetch로 읽어서 "event:"/"data:" 줄을 직접 나눔
 */
export async function chatStream(messages, onTool) {
  const res = await fetch(`${CHAT_API_BASE}/chat/stream`, {
    method: "POST",
    headers: { "Content-Type": "application/json", Accept: "text/event-stream" },
    body: JSON.stringify({ messages }),
  });
  if (!res.ok || !res.body) throw new Error(`API ${res.status}`);

  const reader = res.body.pipeThrough(new TextDecoderStream()).getReader();
  let buffer = "";
  for (;;) {
    const { value, done } = await reader.read();
    if (done) break;
    buffer += value.replace(/\r\n/g, "\n");
    let end;
    while ((end = buffer.indexOf("\n\n")) >= 0) {
      const block = buffer.slice(0, end);
      buffer = buffer.slice(end + 2);
      let event = "message";
      const data = [];
      for (const line of block.split("\n")) {
        if (line.startsWith("event:")) event = line.slice(6).trim();
        else if (line.startsWith("data:")) data.push(line.slice(5).replace(/^ /, ""));
      }
      if (event === "tool") onTool(JSON.parse(data.join("\n")).name);
      else if (event === "result") return JSON.parse(data.join("\n"));
    }
  }
  throw new Error("결과 없이 스트림이 끝났어요");
}

export function fetchCourses() {
  return request("/courses");
}

/** 공유 링크·즐겨찾기의 구간 (#32) */
export function fetchSegment(courseId, params) {
  return request(`/courses/${encodeURIComponent(courseId)}/segment?${params}`);
}

export function fetchRpm() {
  return request("/rpm");
}

// 신청·조회도 백엔드로 직접: 재작성을 거치면 모두 Render 프록시 IP로 보여 반복 요청 제한이 사람별로 안 됨 (#35)
// 로그인해야 신청할 수 있음 (#122)
export function submitGearDrop(payload) {
  return authed("/gear-drops", { method: "POST", body: JSON.stringify(payload) }, CHAT_API_BASE);
}

/** 로그인한 사람의 신청 목록, 최근 것부터 (#122) */
export function fetchMyGearDrops() {
  return authed("/gear-drops/mine", {}, CHAT_API_BASE);
}

/** 내 신청 조회 (#94). 연락처가 주소에 남지 않게 POST */
export function lookupGearDrop(number, phone) {
  return request("/gear-drops/lookup", { method: "POST", body: JSON.stringify({ number, phone }) }, CHAT_API_BASE);
}

// ---- 관리자 (#93). admin 역할로 로그인한 사용자만 (#122) ----

export function fetchGearDrops() {
  return authed("/admin/gear-drops");
}

export function changeGearDropStatus(id, status) {
  return authed(`/admin/gear-drops/${id}/status`, { method: "POST", body: JSON.stringify({ status }) });
}

export function deleteGearDrops(ids) {
  return authed("/admin/gear-drops/delete", { method: "POST", body: JSON.stringify({ ids }) });
}
