import { cautionsOf } from "../lib/cautions.js";
import Modal from "./Modal.jsx";

/** 코스 상세: 경유지, 소개글 자리, 항상 보이는 주의할 점, 공유·스테이션·기어 드롭 버튼 */
export default function DetailDialog({ open, selected, nearStation, onGearDrop, onClose }) {
  const course = selected?.course;
  const cautions = course ? cautionsOf(course, selected.segment) : [];

  function share() {
    if (!course) return;
    navigator.clipboard?.writeText(`${location.origin}${location.pathname}?course=${course.id}`);
  }

  return (
    <Modal open={open && Boolean(course)} onClose={onClose}>
      {course && (
        <div>
          <h2>{course.name}</h2>
          <p>{course.waypoints?.join(" → ")}</p>
          {/* TODO(#26): AI가 미리 생성한 소개글 · 경관 포인트 */}
          <div className="caution">
            <strong>주의할 점</strong> {cautions.join(" · ") || "없음"}
          </div>
        </div>
      )}
      <div className="dialog-actions">
        <button type="button" onClick={share}>공유</button>
        {nearStation && <button type="button">스테이션 이용 안내</button>}
        <button type="button" onClick={onGearDrop}>기어 드롭 신청</button>
        <button type="button" className="secondary" onClick={onClose}>닫기</button>
      </div>
    </Modal>
  );
}
