import { useEffect, useRef } from "react";
import { cautionsOf } from "../lib/cautions.js";
import { isWalk } from "../lib/pace.js";
import { planOf } from "../lib/route.js";

/** "이 코스로 달리기"를 누른 뒤의 출발 요약 (#37). 지도에는 이 구간만 남음 */
export default function RunSummary({ pick, pace, sunset, onStation, onGearDrop, onBack }) {
  const { course, segment, route, near } = pick;
  const { km, shape, est, start } = planOf(pick, pace, sunset);
  const mode = isWalk(pace) ? "걷기" : "러닝";
  const [lat, lng] = route[0];
  // 카카오맵 길찾기: 도착지를 추천 구간의 출발점으로
  const directions = `https://map.kakao.com/link/to/${encodeURIComponent(`${course.name} 출발점`)},${lat},${lng}`;
  const cautions = cautionsOf(course, segment);

  // 누른 카드가 사라지므로 요약으로 포커스를 옮김 (#31)
  const titleRef = useRef(null);
  useEffect(() => titleRef.current.focus(), []);

  return (
    <div className="run-summary">
      <h3 ref={titleRef} tabIndex={-1}>{course.name}</h3>
      <dl>
        <dt>거리</dt>
        <dd>{km}km {shape} · {mode} 약 {est.min}~{est.max}분</dd>
        <dt>출발점</dt>
        <dd>
          {segment ? segment.startName || "지도의 출발 표시" : course.start.name}
          {segment?.startToiletM != null && ` · 화장실 약 ${segment.startToiletM}m`}
        </dd>
        <dt>출발 시각</dt>
        <dd>{start ? `${start} 전 출발 (해가 지기 전에 마치도록)` : "일몰 시각을 확인하지 못했어요. 해가 지기 전에 마쳐 주세요."}</dd>
        <dt>주의할 점</dt>
        <dd className="caution">{cautions.join(" · ") || "없음"}</dd>
      </dl>
      {course.notice && <p className="caution">{course.notice}</p>}
      {isWalk(pace) && <p className="source">걷기에는 장비 대여를 안내하지 않아요. 카드 목록에서 페이스를 바꾸면 신청할 수 있어요.</p>}
      <div className="dialog-actions">
        <a className="button" href={directions} target="_blank" rel="noreferrer">출발점까지 길찾기</a>
        {near && <button type="button" onClick={onStation}>스테이션 이용 안내</button>}
        {/* 걷기 기준이면 러닝 장비 대여는 안내하지 않음 (#38) */}
        {!isWalk(pace) && <button type="button" onClick={onGearDrop}>기어 드롭 신청</button>}
        <button type="button" className="secondary" onClick={onBack}>다른 코스 보기</button>
      </div>
    </div>
  );
}
