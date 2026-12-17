// 페이스 선택과 예상 시간 계산 (#38). 계산식은 서버 CutRouteTool.estimate와 같음:
// (거리 × 페이스 + 오르막 100m당 8분) × 노면 배수(TRAIL·ROCKY 1.15), 범위 ±10%
// 숫자는 backend application.yml의 app.estimate와 맞춰 둠

export const PACES = [
  { label: "걷기", value: 15 },
  { label: "가볍게 조깅", value: 7 }, // 서버 기본값(app.default-pace-min-per-km)과 같음
  { label: "꾸준히 달리기", value: 6 },
];
export const DEFAULT_PACE = 7;
export const WALK_FROM = 12; // 이 페이스(분/km) 이상이면 걷기로 표시

const MINUTES_PER_100M_CLIMB = 8;
const ROUGH_SURFACE_FACTOR = 1.15;
const RANGE_RATIO = 0.1;
const STORAGE_KEY = "pace";

export const isWalk = (pace) => pace >= WALK_FROM;

/** 예상 시간 범위 { min, max } (분) */
export function estimateMinutes(km, climbM, surface, pace) {
  const factor = surface === "TRAIL" || surface === "ROCKY" ? ROUGH_SURFACE_FACTOR : 1;
  const minutes = (km * pace + ((climbM ?? 0) / 100) * MINUTES_PER_100M_CLIMB) * factor;
  return { min: Math.round(minutes * (1 - RANGE_RATIO)), max: Math.round(minutes * (1 + RANGE_RATIO)) };
}

/** 일몰 전에 마치려면 늦어도 이때까지 출발 ("HH:MM"). 느린 쪽(max) 기준. 일몰을 모르면 null */
export function latestStart(sunset, maxMinutes) {
  const m = /^(\d{1,2}):(\d{2})/.exec(sunset || "");
  if (!m) return null;
  const t = Number(m[1]) * 60 + Number(m[2]) - maxMinutes;
  if (t < 0) return null;
  return `${String(Math.floor(t / 60)).padStart(2, "0")}:${String(t % 60).padStart(2, "0")}`;
}

/** 페이스 표시: 7 → "7", 7.5 → "7:30" */
export function formatPace(pace) {
  const whole = Math.floor(pace);
  const sec = Math.round((pace - whole) * 60);
  return sec ? `${whole}:${String(sec).padStart(2, "0")}` : String(whole);
}

export function loadPace() {
  const v = Number(localStorage.getItem(STORAGE_KEY));
  return v > 0 ? v : DEFAULT_PACE;
}

export function savePace(pace) {
  localStorage.setItem(STORAGE_KEY, String(pace));
}
