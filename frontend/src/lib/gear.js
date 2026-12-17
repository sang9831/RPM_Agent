// 기어 드롭 신청 화면의 사이즈 목록, 장소 선택지, 회수 시간 계산 (#30)
import { distanceKm, planOf } from "./route.js";

const BUFFER_MINUTES = 30; // 서버 DraftGearDropTool과 같음
const SAME_PLACE_KM = 0.1;

/** 장비 목록의 sizes("220-300mm", "S/M/L")를 선택지로 */
export function sizeOptions(sizes) {
  const range = /^(\d+)-(\d+)mm$/.exec(sizes || "");
  if (!range) return sizes ? sizes.split("/") : [];
  const list = [];
  for (let mm = Number(range[1]); mm <= Number(range[2]); mm += 5) list.push(`${mm}mm`);
  return list;
}

const pad = (n) => String(n).padStart(2, "0");

/** "2026-12-18T07:00" + 분 → 같은 형식 */
export function addMinutes(at, minutes) {
  const d = new Date(at);
  d.setMinutes(d.getMinutes() + minutes);
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}`;
}

export const minutesBetween = (from, to) => Math.round((new Date(to) - new Date(from)) / 60000);

/** "2026-12-18T07:00" → "12월 18일 07:00" */
export function formatAt(at) {
  const [date, time] = at.split("T");
  const [, month, day] = date.split("-");
  return `${Number(month)}월 ${Number(day)}일 ${time.slice(0, 5)}`;
}

/** 코스 시작·종료 지점이면 그 이름, 아니면 근처 지점 이름과 좌표 (서버 초안과 같은 규칙) */
function placeName(course, point, name) {
  const known = [course.start, course.end].find((p) => p && distanceKm(point, [p.lat, p.lng]) <= SAME_PLACE_KM);
  return known ? known.name : `${name || "경로 위 지점"} (${point[0].toFixed(5)}, ${point[1].toFixed(5)})`;
}

const fields = (d) => ({
  deliveryPlace: d.deliveryPlace,
  deliveryAt: d.deliveryAt.slice(0, 16),
  pickupPlace: d.pickupPlace,
  pickupAt: d.pickupAt.slice(0, 16),
});

/**
 * 받을 곳 선택지 [{ id, label, values }]. 첫 번째가 기본값.
 * AI 초안이 있으면 초안 값, 없으면 카드의 구간으로 채움 (시간은 사용자가 고름)
 */
export function deliveryChoices(pick, draft) {
  const { course, segment, route, near } = pick;
  const roundTrip = segment?.roundTrip;
  const start = segment ? placeName(course, route[0], segment.startName) : course.start.name;
  const end = roundTrip ? start : segment ? placeName(course, route[route.length - 1], segment.endName) : course.end.name;

  const list = draft?.deliveryOptions
    ? draft.deliveryOptions.map((o) => ({
        id: o.deliverTo,
        label: o.deliverTo === "LODGING" ? `숙소 (${o.deliveryPlace})` : "코스 출발점",
        values: fields(o),
      }))
    : [draft
        ? { id: "DRAFT", label: "채팅에서 정한 곳", values: fields(draft) }
        : { id: "SEGMENT_START", label: "코스 출발점", values: { deliveryPlace: start, pickupPlace: end } }];

  if (!draft?.deliveryOptions) {
    list.push({ id: "LODGING", label: "숙소", values: { deliveryPlace: "", pickupPlace: roundTrip ? "" : end } });
  }
  if (near && draft?.deliveryPlace !== near.station.name) {
    const name = near.station.name;
    list.push({ id: "STATION", label: "한림 스테이션", values: { deliveryPlace: name, pickupPlace: roundTrip ? name : end } });
  }
  return list;
}

/** 받은 뒤 회수까지 걸리는 시간 (분): 초안이 있으면 초안 값, 없으면 느린 쪽 예상 시간 + 여유 */
export function pickupGap(pick, pace, draft) {
  return draft ? minutesBetween(draft.deliveryAt, draft.pickupAt) : planOf(pick, pace).est.max + BUFFER_MINUTES;
}
