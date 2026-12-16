/** 코스 카드·상세에 항상 보이는 주의할 점 (데이터와 계산으로만 채움, AI 문장 아님) */
export function cautionsOf(course, segment) {
  const list = [];
  if (course.tags?.carTraffic) list.push("차량 통행 구간 있음");
  if (course.tags?.lateAfternoonCaution) list.push("늦은 오후 진입 자제");
  if (course.tags?.surface && course.tags.surface !== "PAVED") list.push("비가 오면 미끄러울 수 있어요");
  if (course.routeIncomplete) list.push("경로 변경 구간 있음"); // 자세한 내용은 상세의 notice
  // 자른 구간 기준 (cut_route 결과)
  if (segment?.sunsetLimit) list.push(`일몰 전 마치도록 ${segment.sunsetLimit.maxKm}km로 줄임`);
  if (segment?.daylight?.beforeSunrise) list.push(`일출 ${segment.daylight.sunrise} 뒤 출발`);
  if (segment?.direction === "REVERSE") list.push("표식 반대 방향");
  if (segment?.shortBy) list.push(`코스 전체가 ${segment.shortBy}km 짧음`);
  // TODO: 일몰 시각 - 예상 시간으로 "HH:MM 전 출발" 계산 (#28)
  return list;
}
