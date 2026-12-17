// 서버가 보내는 도구 이름 → 진행 문구 (#24). 도구 9개는 backend agent/tools
const LABELS = {
  geocode_place: "위치 찾는 중",
  get_weather: "날씨 확인 중",
  get_sun_times: "일출·일몰 확인 중",
  search_courses: "코스 찾는 중",
  score_courses: "코스 비교 중",
  cut_route: "구간 자르는 중",
  find_station: "스테이션 찾는 중",
  suggest_gear: "장비 고르는 중",
  draft_gear_drop: "기어 드롭 초안 만드는 중",
};

export const toolLabel = (name) => LABELS[name] ?? "확인 중";

/** 지금까지의 단계 목록에 새 도구를 붙임. 같은 문구가 연달아 오면 한 번만 */
export function addStep(steps, name) {
  const label = toolLabel(name);
  return steps[steps.length - 1] === label ? steps : [...steps, label];
}
