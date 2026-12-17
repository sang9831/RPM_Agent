// 내 기어 드롭 신청 조회 (#94): /my-gear-drop. 신청번호와 연락처가 모두 맞으면 신청 내용과 상태를 보여 줌
import { useEffect, useState } from "react";
import * as Api from "./api.js";
import { formatAt } from "./lib/gear.js";

const STATUS = {
  REQUESTED: { label: "신청됨", text: "아직 확정되지 않았어요. RPM이 확인하면 확정됩니다." },
  CONFIRMED: { label: "확정", text: "RPM이 신청을 확정했어요." },
  CANCELED: { label: "취소", text: "취소된 신청이에요." },
};

export default function MyGearDrop() {
  const [found, setFound] = useState(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");

  useEffect(() => {
    document.title = "내 기어 드롭 신청 · 뛰멍쉬멍";
  }, []);

  async function submit(e) {
    e.preventDefault();
    const form = new FormData(e.target);
    setBusy(true);
    setError("");
    setFound(null);
    try {
      setFound(await Api.lookupGearDrop(form.get("number"), form.get("phone")));
    } catch (err) {
      setError(
        err.status === 404 ? "신청을 찾지 못했어요. 신청번호와 연락처를 확인해 주세요."
          : err.status === 429 ? "조회를 여러 번 했어요. 10분 뒤에 다시 해 주세요."
            : "신청을 조회하지 못했어요. 잠시 후 다시 시도해 주세요.",
      );
    } finally {
      setBusy(false);
    }
  }

  return (
    <>
      <header className="topbar admin-bar">
        <h1>뛰멍쉬멍</h1>
        <a href="/">코스 찾기</a>
      </header>
      <main className="admin">
        <form className="admin-login lookup" onSubmit={submit}>
          <h2>내 기어 드롭 신청 조회</h2>
          <input name="number" aria-label="신청번호" placeholder="신청번호 8자리" autoComplete="off" autoCapitalize="characters" maxLength={20} required />
          <input name="phone" type="tel" aria-label="연락처" placeholder="신청할 때 쓴 연락처" autoComplete="tel" maxLength={30} required />
          {error && <p className="caution" role="alert">{error}</p>}
          <button type="submit" disabled={busy}>{busy ? "조회 중" : "조회"}</button>
        </form>
        {found && (
          <article className="run-summary" role="status">
            <h3>{found.courseName} <span className={`status ${found.status.toLowerCase()}`}>{STATUS[found.status].label}</span></h3>
            <p>{STATUS[found.status].text}</p>
            <dl>
              <dt>장비</dt>
              <dd>{found.items.join(", ")}</dd>
              <dt>받기</dt>
              <dd>{formatAt(found.deliveryAt)} · {found.deliveryPlace}</dd>
              <dt>회수</dt>
              <dd>{formatAt(found.pickupAt)} · {found.pickupPlace}</dd>
              <dt>신청한 때</dt>
              <dd>{formatAt(found.createdAt)}</dd>
              <dt>취소·변경</dt>
              <dd>{found.contact}</dd>
            </dl>
          </article>
        )}
      </main>
    </>
  );
}
