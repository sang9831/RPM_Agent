import Modal from "./Modal.jsx";
import { Badge } from "./ui/badge.jsx";
import { Button } from "./ui/button.jsx";

/** 스테이션 이용 안내 (#37). 위치가 확정 전 추정값이라 길찾기 링크는 두지 않음 */
export default function StationDialog({ station, onClose }) {
  return (
    <Modal label="스테이션 이용 안내" open onClose={onClose}>
      <div className="space-y-3">
        <div className="flex flex-wrap items-center gap-2">
          <h2 className="m-0 text-xl font-bold text-foreground">{station.name}</h2>
          <Badge variant="warn">시연 중 · RPM 확인 후 확정</Badge>
        </div>
        <p className="m-0 text-sm text-foreground/90">{station.address}</p>
        <ul className="m-0 pl-5 space-y-1 text-sm text-foreground/90 list-disc marker:text-sea">
          {station.services.map((s) => (
            <li key={s}>{s}</li>
          ))}
        </ul>
        <p className="m-0 text-xs text-muted-foreground">
          아직 준비 중이라 이용할 수 없어요. 운영 시간과 가격은 정해지면 안내할게요.
        </p>
      </div>

      <div className="sticky -bottom-6 -mx-6 -mb-6 px-6 pt-3 pb-5 mt-5 bg-card border-t border-border/70 flex justify-end">
        <Button type="button" variant="secondary" onClick={onClose}>
          닫기
        </Button>
      </div>
    </Modal>
  );
}
