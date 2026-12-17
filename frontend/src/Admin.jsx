// 관리자 페이지 (#93): /admin. 로그인한 뒤 기어 드롭 신청을 보고 확정·취소·삭제
import { useEffect, useState } from "react";
import * as Api from "./api.js";
import { formatAt } from "./lib/gear.js";

const STATUS = { REQUESTED: "신청됨", CONFIRMED: "확정", CANCELED: "취소" };

export default function Admin() {
  const [rows, setRows] = useState(null); // 신청 목록. 로그인 전이면 null
  const [needLogin, setNeedLogin] = useState(false);
  const [filter, setFilter] = useState(""); // "" = 전체
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");

  async function load() {
    setRows(await Api.fetchGearDrops());
    setNeedLogin(false);
  }

  /** 요청하는 동안 버튼을 막고, 로그인이 풀렸으면 로그인 폼으로 */
  async function run(action) {
    setBusy(true);
    setError("");
    try {
      await action();
    } catch (e) {
      if (e.status === 401) {
        setRows(null);
        setNeedLogin(true);
      } else {
        setError(e.status === 503 ? "DB에 연결되지 않아 신청을 불러올 수 없어요." : "처리하지 못했어요. 새로고침한 뒤 다시 시도해 주세요.");
      }
    } finally {
      setBusy(false);
    }
  }

  useEffect(() => {
    document.title = "뛰멍쉬멍 관리자";
    run(load);
  }, []);

  const change = (row, status) => run(async () => {
    await Api.changeGearDropStatus(row.id, status);
    await load();
  });

  const shown = (rows || []).filter((r) => !filter || r.status === filter);

  function removeShown() {
    if (!window.confirm(`화면에 보이는 신청 ${shown.length}건을 지울까요? 이름과 연락처까지 모두 지워지고 되돌릴 수 없어요.`)) return;
    run(async () => {
      await Api.deleteGearDrops(shown.map((r) => r.id));
      await load();
    });
  }

  return (
    <>
      <header className="topbar admin-bar">
        <h1>뛰멍쉬멍 관리자</h1>
        {rows && (
          <button type="button" disabled={busy} onClick={() => run(async () => { await Api.adminLogout(); await load(); })}>로그아웃</button>
        )}
      </header>
      <main className="admin">
        {error && <p className="caution" role="alert">{error}</p>}
        {needLogin && <Login onLogin={() => run(load)} />}
        {rows && (
          <>
            <h2>기어 드롭 신청</h2>
            <div className="admin-tools">
              {["", ...Object.keys(STATUS)].map((s) => (
                <button key={s} type="button" aria-pressed={filter === s} onClick={() => setFilter(s)}>
                  {STATUS[s] || "전체"} {rows.filter((r) => !s || r.status === s).length}
                </button>
              ))}
              <button type="button" disabled={busy} onClick={() => run(load)}>새로고침</button>
              <button type="button" className="danger" disabled={busy || shown.length === 0} onClick={removeShown}>
                보이는 {shown.length}건 삭제
              </button>
            </div>
            {shown.length === 0 && <p className="source">신청이 없어요.</p>}
            {shown.map((r) => (
              <article key={r.id} className="run-summary">
                <h3>{r.courseName} <span className={`status ${r.status.toLowerCase()}`}>{STATUS[r.status]}</span></h3>
                <dl>
                  <dt>신청번호</dt>
                  <dd>{r.id.slice(0, 8).toUpperCase()}</dd>{/* 러너가 받은 번호와 같음 (GearDropService.submit) */}
                  <dt>신청자</dt>
                  <dd>{r.name} · <a href={`tel:${r.phone}`}>{r.phone}</a></dd>
                  <dt>장비</dt>
                  <dd>{r.items.join(", ")}</dd>
                  <dt>받기</dt>
                  <dd>{formatAt(r.deliveryAt)} · {r.deliveryPlace}</dd>
                  <dt>회수</dt>
                  <dd>{formatAt(r.pickupAt)} · {r.pickupPlace}</dd>
                  <dt>신청한 때</dt>
                  <dd>{formatAt(r.createdAt)}</dd>
                </dl>
                <div className="dialog-actions">
                  {r.status !== "CONFIRMED" && <button type="button" disabled={busy} onClick={() => change(r, "CONFIRMED")}>확정</button>}
                  {r.status !== "CANCELED" && <button type="button" className="secondary" disabled={busy} onClick={() => change(r, "CANCELED")}>취소 처리</button>}
                  {r.status !== "REQUESTED" && <button type="button" className="secondary" disabled={busy} onClick={() => change(r, "REQUESTED")}>신청됨으로 되돌리기</button>}
                </div>
              </article>
            ))}
          </>
        )}
      </main>
    </>
  );
}

function Login({ onLogin }) {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");

  async function submit(e) {
    e.preventDefault();
    const form = new FormData(e.target);
    setBusy(true);
    setError("");
    try {
      await Api.adminLogin(form.get("username"), form.get("password"));
      onLogin();
    } catch (err) {
      setError(
        err.status === 401 ? "아이디나 비밀번호가 맞지 않아요."
          : err.status === 429 ? "로그인을 여러 번 시도했어요. 10분 뒤에 다시 해 주세요."
            : "로그인하지 못했어요. 새로고침한 뒤 다시 시도해 주세요.",
      );
      setBusy(false);
    }
  }

  return (
    <form className="admin-login" onSubmit={submit}>
      <h2>관리자 로그인</h2>
      <input name="username" aria-label="아이디" placeholder="아이디" autoComplete="username" required />
      <input name="password" type="password" aria-label="비밀번호" placeholder="비밀번호" autoComplete="current-password" required />
      {error && <p className="caution" role="alert">{error}</p>}
      <button type="submit" disabled={busy}>로그인</button>
    </form>
  );
}
