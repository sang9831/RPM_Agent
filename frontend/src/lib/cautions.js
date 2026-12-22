/** 실제로 달릴 구간과 겹치는 차도 [{ fromKm, toKm, road }]. 자른 구간이 없으면 코스 전체의 차도 */
export function carSectionsOf(course, segment) {
  const sections = course.tags?.carSections ?? [];
  if (!segment) return sections;
  // segment의 fromKm < toKm는 역방향·왕복에서도 같고, 왕복이면 편도 구간 (CutRouteTool.describe)
  return sections
    .map((s) => ({ ...s, fromKm: Math.max(s.fromKm, segment.fromKm), toKm: Math.min(s.toKm, segment.toKm) }))
    .filter((s) => s.fromKm < s.toKm);
}

/** 차도 안내 문구. 차도 정보(OpenStreetMap)는 빠진 곳이 있을 수 있어, 겹치지 않아도 차가 없다고 말하지 않음 */
function carCaution(course, segment) {
  if (!course.tags?.carTraffic) return null;
  if (!course.tags.carSections?.length) return "차량 통행 구간 있음";
  const km = carSectionsOf(course, segment).reduce((sum, s) => sum + s.toKm - s.fromKm, 0) * (segment?.roundTrip ? 2 : 1);
  return km > 0 ? `차도 약 ${km.toFixed(1)}km 포함` : null;
}

/** 코스 카드·상세에 항상 보이는 주의할 점 (데이터와 계산으로만 채움, AI 문장 아님) */
export function cautionsOf(course, segment) {
  const list = [];
  const car = carCaution(course, segment);
  if (car) list.push(car);
  if (course.tags?.lateAfternoonCaution) list.push("늦은 오후 진입 자제");
  if (course.tags?.surface && course.tags.surface !== "PAVED") list.push("비가 오면 미끄러울 수 있어요");
  if (course.routeIncomplete) list.push("경로 변경 구간 있음"); // 자세한 내용은 상세의 notice
  // 자른 구간 기준 (cut_route 결과)
  if (segment?.sunsetLimit) list.push(`일몰 전 마치도록 ${segment.sunsetLimit.maxKm}km로 줄임`);
  if (segment?.daylight?.beforeSunrise) list.push(`일출 ${segment.daylight.sunrise} 뒤 출발`);
  if (segment?.direction === "REVERSE") list.push("표식 반대 방향");
  if (segment?.shortBy) list.push(`코스 전체가 ${segment.shortBy}km 짧음`);
  // "HH:MM 전 출발"은 고른 페이스에 따라 바뀌어서 카드 meta에서 계산 (#38)
  return list;
}
