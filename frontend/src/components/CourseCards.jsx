import { useEffect, useState } from "react";
import { cautionsOf } from "../lib/cautions.js";
import { climbLabel } from "../lib/labels.js";
import { PACES, estimateMinutes, formatPace, isWalk, latestStart } from "../lib/pace.js";

/** 점수순 추천 카드 1~3개. 특보면 카드 대신 안내만 */
export default function CourseCards({ warning, warningType, picks, pace, sunset, onPace, onSelect }) {
  if (warning) {
    return (
      <div className="cards">
        <div className="card">
          {warningType ? `기상특보(${warningType})가 발효 중이에요. ` : ""}오늘은 러닝을 쉬어 가는 걸 권해요.
        </div>
      </div>
    );
  }
  if (picks.length === 0) return null;

  const mode = isWalk(pace) ? "걷기" : "러닝";
  return (
    <>
      <PaceBar pace={pace} onPace={onPace} />
      <div className="cards">
        {picks.map((pick) => {
          const { rec, course, segment } = pick;
          // 자른 구간이 없으면 코스 전체 길이와 오르막으로 계산 (#38)
          const km = segment?.distanceKm ?? course.lengthKm;
          const climbM = segment ? segment.climbM : course.elevationGainM;
          // 예상 시간은 고른 페이스로 화면에서 다시 계산 (서버와 같은 식, 범위 ±10%)
          const est = estimateMinutes(km, climbM, course.tags?.surface, pace);
          const start = latestStart(segment?.daylight?.sunset ?? sunset, est.max);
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
                {km}km{segment?.roundTrip ? " 왕복" : ""} · {mode} 약 {est.min}~{est.max}분 · 오르막{" "}
                {climbLabel(course.tags?.climb)}
                {start ? ` · ${start} 전 출발` : ""}
              </div>
              <p className="reason">{rec.reason}</p>
              <div className="caution">{cautionsOf(course, segment).join(" · ")}</div>
            </div>
          );
        })}
      </div>
    </>
  );
}

/** 5km 기록(분) → 페이스(분/km), 소수 한 자리 */
const toPace = (fiveKmMinutes) => Math.round((Number(fiveKmMinutes) / 5) * 10) / 10;

/** 페이스 버튼 3개와 "5km 몇 분?" 입력칸 */
function PaceBar({ pace, onPace }) {
  const [fiveKm, setFiveKm] = useState("");
  const preset = PACES.some((p) => p.value === pace);

  // 버튼이나 채팅으로 페이스가 바뀌면 입력해 둔 기록은 지움
  useEffect(() => {
    if (fiveKm && toPace(fiveKm) !== pace) setFiveKm("");
  }, [pace]); // eslint-disable-line react-hooks/exhaustive-deps

  function changeFiveKm(e) {
    setFiveKm(e.target.value);
    const minutes = Number(e.target.value);
    if (minutes >= 15 && minutes <= 150) onPace(toPace(minutes));
  }

  return (
    <div className="pace-bar">
      {PACES.map((p) => (
        <button
          key={p.value}
          type="button"
          className={p.value === pace ? "active" : ""}
          aria-pressed={p.value === pace}
          onClick={() => onPace(p.value)}
        >
          {p.label} <small>{formatPace(p.value)}분/km</small>
        </button>
      ))}
      <label className="pace-input">
        5km
        <input type="number" min="15" max="150" inputMode="numeric" value={fiveKm} onChange={changeFiveKm} placeholder="몇" />
        분?
      </label>
      <span className="pace-note">
        {isWalk(pace) ? "걷기 기준이에요" : preset ? "" : `페이스 ${formatPace(pace)}분/km 기준이에요`}
      </span>
    </div>
  );
}
