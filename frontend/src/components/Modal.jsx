import { useEffect, useRef } from "react";

/**
 * 네이티브 <dialog>를 open 값에 맞춰 열고 닫습니다.
 * Esc는 기본 닫기를 막고 onClose를 불러, 열림 상태를 항상 부모가 정하게 합니다.
 * (close 이벤트를 쓰면 상세 → 기어 드롭으로 넘어갈 때 상세가 닫히며 onClose가 불려 새 창까지 닫힘)
 */
export default function Modal({ open, onClose, children }) {
  const ref = useRef(null);

  useEffect(() => {
    const el = ref.current;
    if (!el) return;
    if (open && !el.open) el.showModal();
    if (!open && el.open) el.close();
  }, [open]);

  return (
    <dialog
      ref={ref}
      className="dialog"
      onCancel={(e) => {
        e.preventDefault();
        onClose();
      }}
    >
      {children}
    </dialog>
  );
}
