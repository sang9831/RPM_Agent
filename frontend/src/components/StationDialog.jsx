import Modal from "./Modal.jsx";

/** 스테이션 이용 안내 (#37). 위치가 확정 전 추정값이라 길찾기 링크는 두지 않음 */
export default function StationDialog({ station, onClose }) {
  return (
    <Modal label="스테이션 이용 안내" open onClose={onClose}>
      <h2>
        {station.name} <span className="badge">시연 중 · RPM 확인 후 확정</span>
      </h2>
      <p>{station.address}</p>
      <ul>
        {station.services.map((s) => <li key={s}>{s}</li>)}
      </ul>
      <p className="source">아직 준비 중이라 이용할 수 없어요. 운영 시간과 가격은 정해지면 안내할게요.</p>
      <div className="dialog-actions">
        <button type="button" className="secondary" onClick={onClose}>닫기</button>
      </div>
    </Modal>
  );
}
