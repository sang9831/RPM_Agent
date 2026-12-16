import { cautionsOf } from "../lib/cautions.js";
import { climbLabel } from "../lib/labels.js";

/** 점수순 추천 카드 1~3개. 특보면 카드 대신 안내만 */
export default function CourseCards({ warning, warningType, picks, onSelect }) {
  if (warning) {
    return (
      <div className="cards">
        <div className="card">
          {warningType ? `기상특보(${warningType})가 발효 중이에요. ` : ""}오늘은 러닝을 쉬어 가는 걸 권해요.
        </div>
      </div>
    );
  }

  return (
    <div className="cards">
      {picks.map((pick) => {
        const { rec, course, segment } = pick;
        const km = segment?.distanceKm ?? course.lengthKm;
        // 예상 시간은 범위로 (오르막·노면 보정, ±10%). 예전 결과처럼 범위가 없으면 한 값
        const minutes =
          segment?.estMinutesMin != null && segment?.estMinutesMax != null
            ? `${segment.estMinutesMin}~${segment.estMinutesMax}`
            : segment?.estMinutes;
        const mode = segment?.paceMinPerKm >= 12 ? "걷기" : "러닝";
        return (
          <div
            key={course.id}
            className={`card ${course.type === "FOREST" ? "forest" : ""}`}
            role="button"
            tabIndex={0}
            onClick={() => onSelect(pick)}
            onKeyDown={(e) => (e.key === "Enter" || e.key === " ") && onSelect(pick)}
          >
            <h3>{course.name}</h3>
            <div className="meta">
              {km}km{segment?.roundTrip ? " 왕복" : ""}
              {minutes ? ` · ${mode} 약 ${minutes}분` : ""} · 오르막 {climbLabel(course.tags?.climb)}
            </div>
            <p className="reason">{rec.reason}</p>
            <div className="caution">{cautionsOf(course, segment).join(" · ")}</div>
          </div>
        );
      })}
    </div>
  );
}
