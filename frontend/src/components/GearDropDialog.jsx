import { useState } from "react";
import Modal from "./Modal.jsx";

/**
 * 기어 드롭 신청. 열릴 때마다 새로 마운트되어 AI 초안(suggest_gear, draft_gear_drop)으로 값을 채웁니다.
 * 신청 버튼은 예약 확정이 아니라 RPM에 신청 요청을 보냅니다.
 */
export default function GearDropDialog({ course, catalog, suggested, draft, onSubmit, onClose }) {
  const [gear, setGear] = useState(() =>
    Object.fromEntries(
      catalog.map((g) => [g.id, { checked: suggested.some((s) => s.gearId === g.id), size: "" }]),
    ),
  );
  const [form, setForm] = useState({
    deliveryPlace: draft?.deliveryPlace || course?.start?.name || "",
    deliveryAt: draft?.deliveryAt?.slice(0, 16) || "",
    pickupPlace: draft?.pickupPlace || course?.end?.name || "",
    pickupAt: draft?.pickupAt?.slice(0, 16) || "",
    name: "",
    phone: "",
    consent: false,
  });
  const [sending, setSending] = useState(false);

  const field = (key) => ({
    value: form[key],
    onChange: (e) => setForm((f) => ({ ...f, [key]: e.target.value })),
  });
  const setGearItem = (id, patch) => setGear((g) => ({ ...g, [id]: { ...g[id], ...patch } }));

  async function submit(e) {
    e.preventDefault();
    const items = catalog
      .filter((g) => gear[g.id]?.checked)
      .map((g) => ({ gearId: g.id, size: gear[g.id].size || null }));
    setSending(true);
    try {
      await onSubmit({ ...form, items });
    } catch {
      alert("신청을 보내지 못했어요. 입력값을 확인해 주세요.");
    } finally {
      setSending(false);
    }
  }

  return (
    <Modal label="기어 드롭 신청" open onClose={onClose}>
      <form onSubmit={submit}>
        <h2>
          기어 드롭 신청 <span className="badge">시연 중 · RPM 확인 후 확정</span>
        </h2>

        <fieldset>
          <legend>장비</legend>
          {catalog.map((g) => {
            const reason = suggested.find((s) => s.gearId === g.id)?.reason;
            return (
              <label key={g.id} className="gear-row">
                <input
                  type="checkbox"
                  checked={gear[g.id]?.checked || false}
                  onChange={(e) => setGearItem(g.id, { checked: e.target.checked })}
                />
                <span>{g.name}</span>
                {g.sizes ? (
                  <input
                    placeholder="사이즈"
                    value={gear[g.id]?.size || ""}
                    onChange={(e) => setGearItem(g.id, { size: e.target.value })}
                  />
                ) : (
                  <span />
                )}
                {reason && <small>{reason}</small>}
              </label>
            );
          })}
        </fieldset>

        <fieldset>
          <legend>받을 장소·시간</legend>
          <input required {...field("deliveryPlace")} />
          <input type="datetime-local" required {...field("deliveryAt")} />
        </fieldset>

        <fieldset>
          <legend>회수 장소·시간</legend>
          <input required {...field("pickupPlace")} />
          <input type="datetime-local" required {...field("pickupAt")} />
        </fieldset>

        <fieldset>
          <legend>신청자</legend>
          <input placeholder="이름" required {...field("name")} />
          <input placeholder="연락처" required {...field("phone")} />
          <label>
            <input
              type="checkbox"
              required
              checked={form.consent}
              onChange={(e) => setForm((f) => ({ ...f, consent: e.target.checked }))}
            />{" "}
            신청 처리를 위한 개인정보 수집에 동의합니다 (시연 후 삭제)
          </label>
        </fieldset>

        <div className="dialog-actions">
          <button type="submit" disabled={sending}>기어 드롭 신청</button>
          <button type="button" className="secondary" onClick={onClose}>취소</button>
        </div>
      </form>
    </Modal>
  );
}
