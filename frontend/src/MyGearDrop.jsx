// 내 기어 드롭 신청 조회 (#94): /my-gear-drop. 로그인하면 내 신청 목록(#122), 아니면 신청번호와 연락처로 하나씩 조회
import { useEffect, useState } from "react";
import { ArrowLeft, Search } from "lucide-react";
import * as Api from "./api.js";
import AccountButton from "./components/AccountButton.jsx";
import AuthDialog from "./components/AuthDialog.jsx";
import { Badge } from "./components/ui/badge.jsx";
import { Button, buttonVariants } from "./components/ui/button.jsx";
import { Card } from "./components/ui/card.jsx";
import { Input } from "./components/ui/input.jsx";
import { useAuth } from "./lib/auth.js";
import { formatAt } from "./lib/gear.js";

const STATUS = {
  REQUESTED: { label: "신청됨", variant: "warn", text: "아직 확정되지 않았어요. RPM이 확인하면 확정됩니다." },
  CONFIRMED: { label: "확정", variant: "forest", text: "RPM이 신청을 확정했어요." },
  CANCELED: { label: "취소", variant: "muted", text: "취소된 신청이에요." },
};

export default function MyGearDrop() {
  const [found, setFound] = useState(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const auth = useAuth();
  const [login, setLogin] = useState(false);
  const [mine, setMine] = useState(null); // 로그인한 사람의 신청 목록 | "error" | null(불러오는 중·로그인 전)

  useEffect(() => {
    document.title = "내 기어 드롭 신청 · 뛰멍쉬멍";
  }, []);

  useEffect(() => {
    setMine(null);
    setLogin(false); // 로그인하면 로그인 창을 닫음
    if (auth.user) Api.fetchMyGearDrops().then(setMine, () => setMine("error"));
  }, [auth.user?.id]); // eslint-disable-line react-hooks/exhaustive-deps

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
    <div className="min-h-screen bg-background">
      <header className="px-6 py-2 max-[800px]:px-4 border-b border-border bg-card flex items-center justify-between gap-3">
        <h1 className="m-0 flex items-center shrink-0">
          <img src="/logo-jeju.png" alt="뛰멍쉬멍" className="h-9 sm:h-10 w-auto object-contain select-none" />
        </h1>
        <div className="flex items-center gap-2">
          <a href="/" className={buttonVariants({ variant: "outline", size: "sm" })}>
            <ArrowLeft className="w-3.5 h-3.5" />
            코스 찾기
          </a>
          <AccountButton user={auth.user} onLogin={() => setLogin(true)} />
        </div>
      </header>

      <main className="max-w-xl mx-auto px-4 py-8 space-y-5">
        {auth.user && (
          <section className="space-y-3">
            <h2 className="m-0 text-lg font-bold text-foreground">내 신청</h2>
            {mine === null && <p className="m-0 text-sm text-muted-foreground">불러오는 중…</p>}
            {mine === "error" && (
              <p className="m-0 rounded-lg bg-warn-light px-3 py-2 text-xs font-medium text-warn" role="alert">
                신청 목록을 불러오지 못했어요. 잠시 후 다시 시도해 주세요.
              </p>
            )}
            {Array.isArray(mine) && mine.length === 0 && (
              <p className="m-0 text-sm text-muted-foreground">로그인한 뒤 낸 신청이 아직 없어요.</p>
            )}
            {Array.isArray(mine) && mine.map((r) => <RequestCard key={r.number} request={r} />)}
          </section>
        )}
        {auth.ready && !auth.user && (
          <p className="m-0 text-center text-sm text-muted-foreground">
            <button type="button" onClick={() => setLogin(true)} className="cursor-pointer font-semibold text-sea underline underline-offset-4">
              로그인
            </button>
            하면 내 신청을 한 번에 볼 수 있어요.
          </p>
        )}

        <Card className="p-6 max-w-sm mx-auto">
          <form className="flex flex-col gap-3" onSubmit={submit}>
            <h2 className="m-0 mb-1 text-lg font-bold text-foreground">{auth.user ? "신청번호로 조회" : "내 기어 드롭 신청 조회"}</h2>
            <Input
              name="number"
              aria-label="신청번호"
              placeholder="신청번호 8자리"
              autoComplete="off"
              autoCapitalize="characters"
              maxLength={20}
              required
            />
            <Input
              name="phone"
              type="tel"
              aria-label="연락처"
              placeholder="신청할 때 쓴 연락처"
              autoComplete="tel"
              maxLength={30}
              required
            />
            {error && (
              <p className="m-0 rounded-lg bg-warn-light px-3 py-2 text-xs font-medium text-warn" role="alert">
                {error}
              </p>
            )}
            <Button type="submit" disabled={busy} className="w-full mt-1">
              <Search className="w-4 h-4" />
              {busy ? "조회 중" : "조회"}
            </Button>
          </form>
        </Card>

        {found && <RequestCard request={found} role="status" />}
      </main>
      {login && <AuthDialog reason="로그인하면 내 기어 드롭 신청을 모두 볼 수 있어요." onClose={() => setLogin(false)} />}
    </div>
  );
}

/** 신청 하나. 목록(#122)에는 신청번호가, 번호 조회(#94)에는 취소·변경 연락처가 있음 */
function RequestCard({ request: r, role }) {
  return (
    <Card className="p-5 sm:p-6" role={role}>
      <div className="flex flex-wrap items-center gap-2 mb-1.5">
        <h3 className="m-0 text-lg font-bold text-foreground">{r.courseName}</h3>
        <Badge variant={STATUS[r.status].variant}>{STATUS[r.status].label}</Badge>
      </div>
      <p className="m-0 mb-4 text-sm text-muted-foreground">{STATUS[r.status].text}</p>
      <dl className="grid grid-cols-[auto_1fr] gap-x-4 gap-y-2 m-0 text-sm pt-3 border-t border-border/60">
        {r.number && (
          <>
            <dt className="text-muted-foreground font-medium">신청번호</dt>
            <dd className="m-0 font-mono">{r.number}</dd>
          </>
        )}
        <dt className="text-muted-foreground font-medium">장비</dt>
        <dd className="m-0 break-words">{r.items.join(", ")}</dd>
        <dt className="text-muted-foreground font-medium">받기</dt>
        <dd className="m-0 break-words">{formatAt(r.deliveryAt)} · {r.deliveryPlace}</dd>
        <dt className="text-muted-foreground font-medium">회수</dt>
        <dd className="m-0 break-words">{formatAt(r.pickupAt)} · {r.pickupPlace}</dd>
        <dt className="text-muted-foreground font-medium">신청한 때</dt>
        <dd className="m-0">{formatAt(r.createdAt)}</dd>
        {r.contact && (
          <>
            <dt className="text-muted-foreground font-medium">취소·변경</dt>
            <dd className="m-0 break-words">{r.contact}</dd>
          </>
        )}
      </dl>
    </Card>
  );
}
