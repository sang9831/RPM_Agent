// 공유 링크와 이 브라우저에 저장하는 값: 즐겨찾기, 사이즈 (#32)

/** 카드의 코스와 구간 → "course=olle-14&from=14.2&to=19.1&reverse=true". 개인정보는 넣지 않음 */
export function linkQuery({ course, segment }) {
  const q = new URLSearchParams({ course: course.id });
  if (segment) {
    q.set("from", segment.fromKm);
    q.set("to", segment.toKm);
    if (segment.direction === "REVERSE") q.set("reverse", "true");
    if (segment.roundTrip) q.set("roundTrip", "true");
  }
  return q.toString();
}

function load(key, empty) {
  try {
    return JSON.parse(localStorage.getItem(key)) ?? empty;
  } catch {
    return empty;
  }
}

/** [{ query, name }] */
export const loadFavorites = () => load("favorites", []);
export const saveFavorites = (list) => localStorage.setItem("favorites", JSON.stringify(list));

/** { "220-300mm": "250mm", "S/M/L": "M" } 사이즈 범위가 같은 장비끼리 같은 값을 씀 */
export const loadSizes = () => load("sizes", {});
export const saveSizes = (sizes) => localStorage.setItem("sizes", JSON.stringify({ ...loadSizes(), ...sizes }));
