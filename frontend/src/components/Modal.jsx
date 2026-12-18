import { useEffect, useLayoutEffect, useRef } from "react";

/**
 * 네이티브 <dialog>를 open 값에 맞춰 열고 닫습니다.
 * Esc는 기본 닫기를 막고 onClose를 불러, 열림 상태를 항상 부모가 정하게 합니다.
 * (close 이벤트를 쓰면 상세 → 기어 드롭으로 넘어갈 때 상세가 닫히며 onClose가 불려 새 창까지 닫힘)
 * label은 화면 낭독기가 읽는 창 이름. 닫으면 브라우저가 창을 열기 전 위치로 포커스를 돌려놓음 (#31)
 */
export default function Modal({ open, label, onClose, children }) {
  const ref = useRef(null);

  useEffect(() => {
    const el = ref.current;
    if (!el) return;
    if (open && !el.open) {
      el.showModal();
      el.focus(); // 안 하면 맨 아래 버튼에 포커스가 가서, 긴 창은 아래로 내려간 채 열림
    }
    if (!open && el.open) el.close();
  }, [open]);

  // 열린 채로 화면에서 빠지면(기어 드롭, 스테이션) DOM에서 없어지기 전에 닫아야 포커스가 돌아감
  useLayoutEffect(() => {
    const el = ref.current;
    return () => el.close();
  }, []);

  return (
    <dialog
      ref={ref}
      className="shadcn-dialog w-[min(540px,92vw)] max-h-[88vh] m-auto border border-border rounded-2xl bg-card text-card-foreground p-6 shadow-2xl outline-0 overflow-y-auto"
      tabIndex={-1}
      aria-label={label}
      onCancel={(e) => {
        e.preventDefault();
        onClose();
      }}
    >
      {children}
    </dialog>
  );
}
