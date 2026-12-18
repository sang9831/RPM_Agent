// 관리자 페이지 (#93): /admin. 로그인한 뒤 기어 드롭 신청을 보고 확정·취소·삭제
import { useEffect, useState } from "react";
import { LogOut, RefreshCw, Trash2 } from "lucide-react";
import * as Api from "./api.js";
import { Badge } from "./components/ui/badge.jsx";
import { Button } from "./components/ui/button.jsx";
import { Card } from "./components/ui/card.jsx";
import { Input } from "./components/ui/input.jsx";
import { formatAt } from "./lib/gear.js";
import { cn } from "./lib/utils.js";

const STATUS = { REQUESTED: "신청됨", CONFIRMED: "확정", CANCELED: "취소" };
const STATUS_VARIANT = { REQUESTED: "warn", CONFIRMED: "forest", CANCELED: "muted" };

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
    <div className="min-h-screen bg-background">
      <header className="px-6 py-2 max-[800px]:px-4 border-b border-border bg-card flex items-center justify-between gap-3">
        <h1 className="m-0 flex items-center gap-2 shrink-0">
          <img src="/logo-jeju.png" alt="뛰멍쉬멍" className="h-9 sm:h-10 w-auto object-contain select-none" />
          <span className="text-sm sm:text-base font-bold text-foreground">관리자</span>
        </h1>
        {rows && (
          <Button
            type="button"
            variant="outline"
            size="sm"
            disabled={busy}
            onClick={() => run(async () => { await Api.adminLogout(); await load(); })}
          >
            <LogOut className="w-3.5 h-3.5" />
            로그아웃
          </Button>
        )}
      </header>

      <main className="max-w-3xl mx-auto px-4 py-6 space-y-4">
        {error && (
          <p className="m-0 rounded-xl border border-warn/25 bg-warn-light px-4 py-2.5 text-sm font-medium text-warn" role="alert">
            {error}
          </p>
        )}
        {needLogin && <Login onLogin={() => run(load)} />}
        {rows && (
          <>
            <h2 className="m-0 text-lg font-bold text-foreground">기어 드롭 신청</h2>
            <div className="flex flex-wrap items-center gap-1.5">
              {["", ...Object.keys(STATUS)].map((s) => {
                const active = filter === s;
                return (
                  <button
                    key={s}
                    type="button"
                    aria-pressed={active}
                    onClick={() => setFilter(s)}
                    className={cn(
                      "px-3.5 py-1.5 rounded-xl border text-xs sm:text-sm font-medium transition-colors cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring",
                      active
                        ? "border-sea bg-sea text-white shadow-2xs"
                        : "border-border bg-card text-foreground hover:border-sea/40 hover:bg-sea-light/40",
                    )}
                  >
                    {STATUS[s] || "전체"} {rows.filter((r) => !s || r.status === s).length}
                  </button>
                );
              })}
              <Button type="button" variant="outline" size="sm" disabled={busy} onClick={() => run(load)} className="h-8.5">
                <RefreshCw className="w-3.5 h-3.5" />
                새로고침
              </Button>
              <Button
                type="button"
                variant="destructive"
                size="sm"
                disabled={busy || shown.length === 0}
                onClick={removeShown}
                className="h-8.5"
              >
                <Trash2 className="w-3.5 h-3.5" />
                보이는 {shown.length}건 삭제
              </Button>
            </div>

            {shown.length === 0 && <p className="text-sm text-muted-foreground py-4">신청이 없어요.</p>}

            <div className="space-y-3">
              {shown.map((r) => (
                <Card key={r.id} className="p-4 sm:p-5">
                  <div className="flex flex-wrap items-center gap-2 mb-3">
                    <h3 className="m-0 text-base font-bold text-foreground">{r.courseName}</h3>
                    <Badge variant={STATUS_VARIANT[r.status]}>{STATUS[r.status]}</Badge>
                  </div>
                  <dl className="grid grid-cols-[auto_1fr] gap-x-4 gap-y-1.5 m-0 text-sm">
                    <dt className="text-muted-foreground font-medium">신청번호</dt>
                    <dd className="m-0 font-mono text-xs sm:text-sm">{r.id.slice(0, 8).toUpperCase()}</dd>{/* 러너가 받은 번호와 같음 (GearDropService.submit) */}
                    <dt className="text-muted-foreground font-medium">신청자</dt>
                    <dd className="m-0 break-words">
                      {r.name} · <a href={`tel:${r.phone}`} className="text-sea hover:underline">{r.phone}</a>
                    </dd>
                    <dt className="text-muted-foreground font-medium">장비</dt>
                    <dd className="m-0 break-words">{r.items.join(", ")}</dd>
                    <dt className="text-muted-foreground font-medium">받기</dt>
                    <dd className="m-0 break-words">{formatAt(r.deliveryAt)} · {r.deliveryPlace}</dd>
                    <dt className="text-muted-foreground font-medium">회수</dt>
                    <dd className="m-0 break-words">{formatAt(r.pickupAt)} · {r.pickupPlace}</dd>
                    <dt className="text-muted-foreground font-medium">신청한 때</dt>
                    <dd className="m-0">{formatAt(r.createdAt)}</dd>
                  </dl>
                  <div className="flex flex-wrap justify-end gap-2 mt-4 pt-3 border-t border-border/60">
                    {r.status !== "CONFIRMED" && (
                      <Button type="button" size="sm" disabled={busy} onClick={() => change(r, "CONFIRMED")}>
                        확정
                      </Button>
                    )}
                    {r.status !== "CANCELED" && (
                      <Button type="button" variant="secondary" size="sm" disabled={busy} onClick={() => change(r, "CANCELED")}>
                        취소 처리
                      </Button>
                    )}
                    {r.status !== "REQUESTED" && (
                      <Button type="button" variant="outline" size="sm" disabled={busy} onClick={() => change(r, "REQUESTED")}>
                        신청됨으로 되돌리기
                      </Button>
                    )}
                  </div>
                </Card>
              ))}
            </div>
          </>
        )}
      </main>
    </div>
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
    <Card className="max-w-xs mx-auto mt-[8vh] p-6">
      <form className="flex flex-col gap-3" onSubmit={submit}>
        <h2 className="m-0 mb-1 text-lg font-bold text-foreground">관리자 로그인</h2>
        <Input name="username" aria-label="아이디" placeholder="아이디" autoComplete="username" required />
        <Input name="password" type="password" aria-label="비밀번호" placeholder="비밀번호" autoComplete="current-password" required />
        {error && (
          <p className="m-0 rounded-lg bg-warn-light px-3 py-2 text-xs font-medium text-warn" role="alert">
            {error}
          </p>
        )}
        <Button type="submit" disabled={busy} className="w-full mt-1">
          로그인
        </Button>
      </form>
    </Card>
  );
}
