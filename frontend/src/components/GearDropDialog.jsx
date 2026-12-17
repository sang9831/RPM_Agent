import { useEffect, useRef, useState } from "react";
import { addMinutes, deliveryChoices, formatAt, minutesBetween, pickupGap, sizeOptions } from "../lib/gear.js";
import { loadSizes, saveSizes } from "../lib/saved.js";
import Modal from "./Modal.jsx";

const UNKNOWN_SIZE = "RPM 현장 확인";
const Badge = () => <span className="badge">시연 중 · RPM 확인 후 확정</span>;

/**
 * 기어 드롭 신청 (#30). 열릴 때마다 새로 마운트되어 AI 초안(suggest_gear, draft_gear_drop)으로 값을 채웁니다.
 * 신청 버튼은 예약 확정이 아니라 RPM에 신청 요청을 보냅니다. 보내고 나면 같은 창에 신청 요약을 보여 줍니다.
 * gear, draft는 이 코스로 만든 것만 받습니다 (없으면 null).
 */
export default function GearDropDialog({ pick, pace, catalog, gear: suggestion, draft, onSubmit, onDiscard, onClose }) {
  const suggested = suggestion?.items || [];
  const [gear, setGear] = useState(() => {
    const sizes = loadSizes(); // 지난번 신청한 사이즈 (#32)
    return Object.fromEntries(
      catalog.map((g) => [g.id, {
        checked: suggested.some((s) => s.gearId === g.id),
        size: sizeOptions(g.sizes).includes(sizes[g.sizes]) ? sizes[g.sizes] : "",
      }]),
    );
  });
  const choices = deliveryChoices(pick, draft);
  const [choice, setChoice] = useState(choices[0].id);
  const [form, setForm] = useState({
    deliveryAt: "",
    pickupAt: "",
    name: "",
    phone: "",
    consent: false,
    ...choices[0].values,
  });
  const [gap, setGap] = useState(() => pickupGap(pick, pace, draft)); // 받은 뒤 회수까지 (분)
  const [sending, setSending] = useState(false);
  const [error, setError] = useState("");
  const [saved, setSaved] = useState(null); // 서버가 돌려준 신청 결과

  const items = catalog
    .filter((g) => gear[g.id].checked)
    .map((g) => ({ gearId: g.id, size: gear[g.id].size || null }));

  const field = (key) => ({
    value: form[key],
    onChange: (e) => setForm((f) => ({ ...f, [key]: e.target.value })),
  });
  const setGearItem = (id, patch) => setGear((g) => ({ ...g, [id]: { ...g[id], ...patch } }));

  function choose(c) {
    setChoice(c.id);
    setForm((f) => ({ ...f, ...c.values }));
    if (c.values.deliveryAt) setGap(minutesBetween(c.values.deliveryAt, c.values.pickupAt));
  }

  /** 받을 시간을 바꾸면 회수 시간도 같은 간격으로 따라감. 회수 시간을 직접 고치면 그 간격을 씀 */
  function changeDeliveryAt(e) {
    const at = e.target.value;
    setForm((f) => ({ ...f, deliveryAt: at, pickupAt: at ? addMinutes(at, gap) : f.pickupAt }));
  }

  function changePickupAt(e) {
    const at = e.target.value;
    setForm((f) => ({ ...f, pickupAt: at }));
    if (at && form.deliveryAt && at > form.deliveryAt) setGap(minutesBetween(form.deliveryAt, at));
  }

  async function submit(e) {
    e.preventDefault();
    if (items.length === 0) {
      setError("빌릴 장비를 하나 이상 골라 주세요.");
      return;
    }
    setSending(true);
    setError("");
    try {
      setSaved(await onSubmit({ ...form, items }));
      saveSizes(Object.fromEntries(
        catalog.filter((g) => gear[g.id].checked && gear[g.id].size).map((g) => [g.sizes, gear[g.id].size]),
      ));
    } catch (err) {
      setError(
        err.status === 429
          ? "신청을 여러 번 보냈어요. 10분 뒤에 다시 시도해 주세요."
          : "신청을 보내지 못했어요. 잠시 후 다시 시도해 주세요.",
      );
    } finally {
      setSending(false);
    }
  }

  if (saved) {
    return (
      <Modal label="기어 드롭 신청 완료" open onClose={onClose}>
        <Done saved={saved} courseName={pick.course.name} catalog={catalog} onClose={onClose} />
      </Modal>
    );
  }

  return (
    <Modal label="기어 드롭 신청" open onClose={onClose}>
      <form onSubmit={submit}>
        <h2>기어 드롭 신청 <Badge /></h2>
        <p className="source">{pick.course.name} · 가격은 아직 정해지지 않았어요.</p>

        <fieldset>
          <legend>장비</legend>
          {catalog.map((g) => {
            const reason = suggested.find((s) => s.gearId === g.id)?.reason;
            const { checked, size } = gear[g.id];
            return (
              <div key={g.id} className="gear-row">
                <label>
                  <input type="checkbox" checked={checked} onChange={(e) => setGearItem(g.id, { checked: e.target.checked })} />
                  {g.name}
                </label>
                {checked && g.sizes && (
                  <select aria-label={`${g.name} 사이즈`} value={size} onChange={(e) => setGearItem(g.id, { size: e.target.value })}>
                    <option value="">모름 · {UNKNOWN_SIZE}</option>
                    {sizeOptions(g.sizes).map((s) => <option key={s}>{s}</option>)}
                  </select>
                )}
                {reason && <small>{reason}</small>}
              </div>
            );
          })}
          {suggestion?.note && <p className="source">{suggestion.note}</p>}
        </fieldset>

        <fieldset>
          <legend>받을 장소·시간</legend>
          <div className="choices">
            {choices.map((c) => (
              <label key={c.id}>
                <input type="radio" name="deliverTo" checked={choice === c.id} onChange={() => choose(c)} /> {c.label}
              </label>
            ))}
          </div>
          <input required aria-label="받을 장소" placeholder="숙소 이름이나 주소" {...field("deliveryPlace")} />
          <input type="datetime-local" required aria-label="받을 시간" min={addMinutes(new Date(), 0)} value={form.deliveryAt} onChange={changeDeliveryAt} />
        </fieldset>

        <fieldset>
          <legend>회수 장소·시간</legend>
          <input required aria-label="회수 장소" placeholder="회수할 장소" {...field("pickupPlace")} />
          <input type="datetime-local" required aria-label="회수 시간" min={form.deliveryAt} value={form.pickupAt} onChange={changePickupAt} />
          <p className="source">받을 시간에 예상 러닝 시간과 여유 시간을 더해 채워요. 바꿀 수 있어요.</p>
        </fieldset>
        {/* 초안의 확인 문구는 초안 장소(첫 선택지)에만 해당 */}
        {choice === choices[0].id && draft?.confirm?.map((c) => <p key={c} className="caution">{c}</p>)}

        <fieldset>
          <legend>신청자</legend>
          <input placeholder="이름" aria-label="이름" autoComplete="name" required {...field("name")} />
          <input type="tel" placeholder="연락처" aria-label="연락처" autoComplete="tel" required {...field("phone")} />
          <label>
            <input
              type="checkbox"
              required
              checked={form.consent}
              onChange={(e) => setForm((f) => ({ ...f, consent: e.target.checked }))}
            />{" "}
            신청 처리를 위한 개인정보(이름, 연락처) 수집에 동의합니다 (시연 후 삭제)
          </label>
        </fieldset>

        {error && <p className="caution" role="alert">{error}</p>}
        <div className="dialog-actions">
          <button type="submit" disabled={sending}>{sending ? "보내는 중" : "기어 드롭 신청"}</button>
          <button type="button" className="secondary" disabled={sending} onClick={onDiscard}>안 빌릴래요</button>
        </div>
      </form>
    </Modal>
  );
}

/** 신청 완료: 신청 요약과 취소·변경 문의처 */
function Done({ saved, courseName, catalog, onClose }) {
  const { request, contact } = saved;
  const titleRef = useRef(null);
  useEffect(() => titleRef.current.focus(), []);

  return (
    <div className="run-summary">
      <h3 ref={titleRef} tabIndex={-1}>기어 드롭 신청을 보냈어요 <Badge /></h3>
      <p>아직 예약이 확정된 것은 아니에요. RPM이 확인하면 확정됩니다.</p>
      <dl>
        <dt>신청번호</dt>
        <dd><strong>{saved.number}</strong> · 상태를 조회할 때 연락처와 함께 필요해요</dd>
        <dt>코스</dt>
        <dd>{courseName}</dd>
        <dt>장비</dt>
        <dd>
          {request.items.map(({ gearId, size }) => {
            const g = catalog.find((c) => c.id === gearId);
            return <div key={gearId}>{g.name}{g.sizes && ` · ${size || `사이즈 ${UNKNOWN_SIZE}`}`}</div>;
          })}
        </dd>
        <dt>받기</dt>
        <dd>{formatAt(request.deliveryAt)} · {request.deliveryPlace}</dd>
        <dt>회수</dt>
        <dd>{formatAt(request.pickupAt)} · {request.pickupPlace}</dd>
        <dt>신청자</dt>
        <dd>{request.name} · {request.phone}</dd>
        <dt>취소·변경</dt>
        <dd>{contact}</dd>
      </dl>
      <div className="dialog-actions">
        <a className="button" href="/my-gear-drop" target="_blank" rel="noreferrer">신청 조회</a>
        <button type="button" onClick={onClose}>확인</button>
      </div>
    </div>
  );
}
