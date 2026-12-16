/** 코드값 → 화면 표시. 기준은 data/scripts/build_courses.py "오르막 계산" (km당 오르막) */
const CLIMB_LABELS = { LOW: "평탄", MID: "조금", HIGH: "많음" };

export function climbLabel(climb) {
  return CLIMB_LABELS[climb] ?? "-";
}
