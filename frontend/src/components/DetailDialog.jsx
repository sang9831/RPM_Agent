import { useState } from "react";
import { cautionsOf } from "../lib/cautions.js";
import { linkQuery } from "../lib/saved.js";
import Modal from "./Modal.jsx";

/** 코스 상세: 경유지, 소개글 자리, 항상 보이는 주의할 점, 공유·스테이션·기어 드롭 버튼 */
export default function DetailDialog({ open, selected, walking, favorite, onFavorite, onRun, onStation, onGearDrop, onClose }) {
  const course = selected?.course;
  const segment = selected?.segment;
  const cautions = course ? cautionsOf(course, selected.segment) : [];

  const link = course ? `${location.origin}/?${linkQuery(selected)}` : "";
  const [shared, setShared] = useState(null); // { link, copied }

  /** 보고 있는 코스와 구간을 여는 링크 복사 (#32). 복사가 막힌 브라우저면 링크를 보여 줌 */
  async function share() {
    try {
      await navigator.clipboard.writeText(link);
      setShared({ link, copied: true });
    } catch {
      setShared({ link, copied: false });
    }
  }

  return (
    <Modal label="코스 상세" open={open && Boolean(course)} onClose={onClose}>
      {course && (
        <div>
          <h2>{course.name}</h2>
          {/* 자른 구간이면 코스 전체 대신 그 구간과 지나는 경유지 (#78) */}
          {segment ? (
            <>
              {segment.label && <p>{segment.label}</p>}
              {segment.waypoints && <p>지나는 곳: {segment.waypoints.join(" → ")}</p>}
              {!segment.label && !segment.waypoints && <p>코스 일부 구간이에요. 위치는 지도에서 확인해 주세요.</p>}
            </>
          ) : (
            <p>{course.waypoints?.join(" → ")}</p>
          )}
          {/* AI가 미리 쓰고 사람이 검수한 소개글·경관 포인트 (#26). 숫자·주의할 점은 아래 데이터 칸에서 */}
          {course.intro && <p className="intro">{course.intro}</p>}
          {course.scenicPoints?.length > 0 && (
            <ul className="scenic">
              {course.scenicPoints.map((p) => (
                <li key={p.name}>
                  <strong>{p.name}</strong> {p.note}
                </li>
              ))}
            </ul>
          )}
          <div className="caution">
            <strong>주의할 점</strong> {cautions.join(" · ") || "없음"}
          </div>
          {course.tags?.carSections?.length > 0 && (
            <p className="caution">
              차량 통행 구간:{" "}
              {course.tags.carSections.map((s) => `${s.fromKm}~${s.toKm}km ${s.road}`).join(", ")}
            </p>
          )}
          {course.notice && <p className="caution">{course.notice}</p>}
          {course.missingSection && <p className="caution">지도에 없는 구간: {course.missingSection}</p>}
          {course.dataCheckedAt && (
            <p className="source">
              데이터 확인 {course.dataCheckedAt}
              {" · 지명·도로 © OpenStreetMap"}
              {course.sourceUrl && <> · <a href={course.sourceUrl} target="_blank" rel="noreferrer">출처</a></>}
            </p>
          )}
        </div>
      )}
      {shared && shared.link === link && (
        <p className="source share-link" role="status">
          {shared.copied ? "링크를 복사했어요." : <>이 링크를 복사해 주세요: {link}</>}
        </p>
      )}
      {walking && <p className="source">걷기에는 장비 대여를 안내하지 않아요. 카드 목록에서 페이스를 바꾸면 신청할 수 있어요.</p>}
      <div className="dialog-actions">
        <button type="button" onClick={onRun}>이 코스로 달리기</button>
        <button type="button" onClick={share}>공유</button>
        <button type="button" aria-pressed={favorite} onClick={onFavorite}>{favorite ? "★ 즐겨찾기 해제" : "☆ 즐겨찾기"}</button>
        {selected?.near && <button type="button" onClick={onStation}>스테이션 이용 안내</button>}
        {/* 걷기 기준이면 러닝 장비 대여는 안내하지 않음 (#38) */}
        {!walking && <button type="button" onClick={onGearDrop}>기어 드롭 신청</button>}
        <button type="button" className="secondary" onClick={onClose}>닫기</button>
      </div>
    </Modal>
  );
}
