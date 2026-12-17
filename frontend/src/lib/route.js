// 추천한 경로(자른 구간, 없으면 코스 전체)로 계산하는 카드·출발 요약 표시 값 (#28, #37)
import { estimateMinutes, latestStart } from "./pace.js";

const STATION_NEAR_KM = 1; // 서버 FindStationTool.NEAR_KM과 같음
const LOOP_KM = 0.2; // 출발점과 도착점이 이보다 가까우면 순환

/** 두 점 [위도, 경도] 사이 직선거리 (km) */
export function distanceKm([lat1, lng1], [lat2, lng2]) {
  const rad = Math.PI / 180;
  const h =
    Math.sin(((lat2 - lat1) * rad) / 2) ** 2 +
    Math.cos(lat1 * rad) * Math.cos(lat2 * rad) * Math.sin(((lng2 - lng1) * rad) / 2) ** 2;
  return 2 * 6371 * Math.asin(Math.sqrt(h));
}

/** 왕복 / 순환 / 편도 */
export function routeShape(route, segment) {
  if (segment?.roundTrip) return "왕복";
  if (!route?.length) return "";
  return distanceKm(route[0], route[route.length - 1]) <= LOOP_KM ? "순환" : "편도";
}

/** 거리, 형태, 예상 시간, 출발 제한 시각 */
export function planOf({ course, segment, route }, pace, sunset) {
  // 자른 구간이 없으면 코스 전체 길이와 오르막으로 계산 (#38)
  const km = segment?.distanceKm ?? course.lengthKm;
  const climbM = segment ? segment.climbM : course.elevationGainM;
  // 예상 시간은 고른 페이스로 화면에서 다시 계산 (서버와 같은 식, 범위 ±10%)
  const est = estimateMinutes(km, climbM, course.tags?.surface, pace);
  const start = latestStart(segment?.daylight?.sunset ?? sunset, est.max);
  return { km, shape: routeShape(route, segment), est, start };
}

/** 추천 경로에서 1km 안에 있는 가장 가까운 스테이션 { station, km }. 없으면 null */
export function nearStation(route, stations) {
  let best = null;
  for (const station of stations) {
    for (const point of route || []) {
      const km = distanceKm(point, [station.lat, station.lng]);
      if (km <= STATION_NEAR_KM && (!best || km < best.km)) best = { station, km };
    }
  }
  return best;
}
