import { useEffect, useRef, useState } from "react";
import { MapPin } from "lucide-react";
import { addMinutes, deliveryChoices, formatAt, minutesBetween, pickupGap, sizeOptions } from "../lib/gear.js";
import { loadSizes, saveSizes } from "../lib/saved.js";
import Modal from "./Modal.jsx";
import PlaceSearch from "./PlaceSearch.jsx";
import { Badge } from "./ui/badge.jsx";
import { Button, buttonVariants } from "./ui/button.jsx";
import { Input } from "./ui/input.jsx";

const UNKNOWN_SIZE = "RPM 현장 확인";
const DemoBadge = () => <Badge variant="warn">시연 중 · RPM 확인 후 확정</Badge>;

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
  const [searching, setSearching] = useState(null); // 카카오맵에서 찾는 중인 칸: "deliveryPlace" | "pickupPlace"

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
    if (!form.deliveryPlace || !form.pickupPlace) {
      setError("받을 장소와 회수 장소를 검색해서 골라 주세요.");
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
          : err.status === 401
          ? "로그인이 풀렸어요. 다시 로그인한 뒤 신청해 주세요."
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
      <form onSubmit={submit} className="space-y-4">
        <div>
          <div className="flex flex-wrap items-center gap-2">
            <h2 className="m-0 text-xl font-bold text-foreground">기어 드롭 신청</h2>
            <DemoBadge />
          </div>
          <p className="mt-1 mb-0 text-xs text-muted-foreground">{pick.course.name} · 가격은 아직 정해지지 않았어요.</p>
        </div>

        <fieldset className="rounded-xl border border-border p-3.5 m-0 space-y-2.5 bg-background/40">
          <legend className="px-1.5 text-xs font-semibold text-muted-foreground">장비</legend>
          {catalog.map((g) => {
            const reason = suggested.find((s) => s.gearId === g.id)?.reason;
            const { checked, size } = gear[g.id];
            return (
              <div key={g.id} className="flex flex-wrap items-center justify-between gap-2 min-h-[34px] text-sm">
                <label className="inline-flex items-center gap-2 cursor-pointer font-medium">
                  <input
                    type="checkbox"
                    checked={checked}
                    onChange={(e) => setGearItem(g.id, { checked: e.target.checked })}
                    className="h-4 w-4 accent-sea rounded"
                  />
                  {g.name}
                </label>
                {checked && g.sizes && (
                  <select
                    aria-label={`${g.name} 사이즈`}
                    value={size}
                    onChange={(e) => setGearItem(g.id, { size: e.target.value })}
                    className="ios-input-safe h-8 px-2.5 border border-input rounded-lg bg-card text-xs text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
                  >
                    <option value="">모름 · {UNKNOWN_SIZE}</option>
                    {sizeOptions(g.sizes).map((s) => (
                      <option key={s}>{s}</option>
                    ))}
                  </select>
                )}
                {reason && <small className="basis-full text-xs text-muted-foreground pl-6">{reason}</small>}
              </div>
            );
          })}
          {suggestion?.note && <p className="m-0 text-xs text-muted-foreground pt-1">{suggestion.note}</p>}
        </fieldset>

        <fieldset className="rounded-xl border border-border p-3.5 m-0 space-y-2.5 bg-background/40">
          <legend className="px-1.5 text-xs font-semibold text-muted-foreground">받을 장소·시간</legend>
          <div className="flex flex-wrap gap-3 text-sm">
            {choices.map((c) => (
              <label key={c.id} className="inline-flex items-center gap-1.5 cursor-pointer">
                <input
                  type="radio"
                  name="deliverTo"
                  checked={choice === c.id}
                  onChange={() => choose(c)}
                  className="accent-sea"
                />
                {c.label}
              </label>
            ))}
          </div>
          <PlaceField label="받을 장소" value={form.deliveryPlace} onSearch={() => setSearching("deliveryPlace")} />
          <Input
            type="datetime-local"
            required
            aria-label="받을 시간"
            min={addMinutes(new Date(), 0)}
            value={form.deliveryAt}
            onChange={changeDeliveryAt}
          />
        </fieldset>

        <fieldset className="rounded-xl border border-border p-3.5 m-0 space-y-2.5 bg-background/40">
          <legend className="px-1.5 text-xs font-semibold text-muted-foreground">회수 장소·시간</legend>
          <PlaceField label="회수 장소" value={form.pickupPlace} onSearch={() => setSearching("pickupPlace")} />
          <Input
            type="datetime-local"
            required
            aria-label="회수 시간"
            min={form.deliveryAt}
            value={form.pickupAt}
            onChange={changePickupAt}
          />
          <p className="m-0 text-xs text-muted-foreground">받을 시간에 예상 러닝 시간과 여유 시간을 더해 채워요. 바꿀 수 있어요.</p>
        </fieldset>

        {/* 초안의 확인 문구는 초안 장소(첫 선택지)에만 해당 */}
        {choice === choices[0].id &&
          draft?.confirm?.map((c) => (
            <p key={c} className="m-0 text-xs font-medium text-warn">
              {c}
            </p>
          ))}

        <fieldset className="rounded-xl border border-border p-3.5 m-0 space-y-2.5 bg-background/40">
          <legend className="px-1.5 text-xs font-semibold text-muted-foreground">신청자</legend>
          <Input placeholder="이름" aria-label="이름" autoComplete="name" required {...field("name")} />
          <Input type="tel" placeholder="연락처" aria-label="연락처" autoComplete="tel" required {...field("phone")} />
          <label className="flex items-start gap-2 text-xs leading-relaxed text-foreground/90 cursor-pointer pt-1">
            <input
              type="checkbox"
              required
              checked={form.consent}
              onChange={(e) => setForm((f) => ({ ...f, consent: e.target.checked }))}
              className="mt-0.5 h-4 w-4 accent-sea rounded shrink-0"
            />
            <span>신청 처리를 위한 개인정보(이름, 연락처) 수집에 동의합니다 (시연 후 삭제)</span>
          </label>
        </fieldset>

        {error && (
          <p className="m-0 rounded-lg bg-warn-light px-3 py-2 text-xs font-medium text-warn" role="alert">
            {error}
          </p>
        )}

        <div className="sticky -bottom-6 -mx-6 -mb-6 px-6 pt-3 pb-5 mt-4 bg-card border-t border-border/70 flex flex-wrap justify-end gap-2">
          <Button type="submit" disabled={sending}>
            {sending ? "보내는 중" : "신청"}
          </Button>
          <Button type="button" variant="secondary" disabled={sending} onClick={onDiscard}>
            취소
          </Button>
        </div>
      </form>
      {searching && (
        <PlaceSearch
          title={searching === "deliveryPlace" ? "받을 장소 검색" : "회수 장소 검색"}
          onSave={(place) => {
            setForm((f) => ({ ...f, [searching]: place }));
            setSearching(null);
          }}
          onClose={() => setSearching(null)}
        />
      )}
    </Modal>
  );
}

/** 고른 장소를 보여 주고, 버튼으로 카카오맵 장소 검색 창을 엶 */
function PlaceField({ label, value, onSearch }) {
  return (
    <div className="flex items-center gap-2">
      <p className={`m-0 flex-1 min-h-9 px-3 py-2 rounded-lg border border-input text-sm ${value ? "text-foreground" : "text-muted-foreground"}`}>
        {value || `${label}를 검색해 주세요`}
      </p>
      <Button type="button" variant="outline" aria-label={`${label} 검색`} onClick={onSearch}>
        <MapPin className="h-4 w-4" />
        {value ? "바꾸기" : "검색"}
      </Button>
    </div>
  );
}

/** 신청 완료: 신청 요약과 취소·변경 문의처 */
function Done({ saved, courseName, catalog, onClose }) {
  const { request, contact } = saved;
  const titleRef = useRef(null);
  useEffect(() => titleRef.current.focus(), []);

  return (
    <div className="space-y-3">
      <div className="flex flex-wrap items-center gap-2">
        <h3 ref={titleRef} tabIndex={-1} className="m-0 text-lg font-bold text-foreground outline-0">
          기어 드롭 신청을 보냈어요
        </h3>
        <DemoBadge />
      </div>
      <p className="m-0 text-sm text-muted-foreground">아직 예약이 확정된 것은 아니에요. RPM이 확인하면 확정됩니다.</p>
      <dl className="grid grid-cols-[auto_1fr] gap-x-4 gap-y-2 m-0 text-sm pt-2 border-t border-border/60">
        <dt className="text-muted-foreground font-medium">신청번호</dt>
        <dd className="m-0">
          <strong className="text-sea">{saved.number}</strong> · 상태를 조회할 때 연락처와 함께 필요해요
        </dd>
        <dt className="text-muted-foreground font-medium">코스</dt>
        <dd className="m-0">{courseName}</dd>
        <dt className="text-muted-foreground font-medium">장비</dt>
        <dd className="m-0 space-y-0.5">
          {request.items.map(({ gearId, size }) => {
            const g = catalog.find((c) => c.id === gearId);
            return <div key={gearId}>{g.name}{g.sizes && ` · ${size || `사이즈 ${UNKNOWN_SIZE}`}`}</div>;
          })}
        </dd>
        <dt className="text-muted-foreground font-medium">받기</dt>
        <dd className="m-0">{formatAt(request.deliveryAt)} · {request.deliveryPlace}</dd>
        <dt className="text-muted-foreground font-medium">회수</dt>
        <dd className="m-0">{formatAt(request.pickupAt)} · {request.pickupPlace}</dd>
        <dt className="text-muted-foreground font-medium">신청자</dt>
        <dd className="m-0">{request.name} · {request.phone}</dd>
        <dt className="text-muted-foreground font-medium">취소·변경</dt>
        <dd className="m-0">{contact}</dd>
      </dl>

      <div className="sticky -bottom-6 -mx-6 -mb-6 px-6 pt-3 pb-5 mt-4 bg-card border-t border-border/70 flex flex-wrap justify-end gap-2">
        <a className={buttonVariants({ variant: "outline" })} href="/my-gear-drop" target="_blank" rel="noreferrer">
          신청 조회
        </a>
        <Button type="button" onClick={onClose}>
          확인
        </Button>
      </div>
    </div>
  );
}
