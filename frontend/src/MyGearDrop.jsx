// 내 기어 드롭 신청 조회 (#94): /my-gear-drop. 신청번호와 연락처가 모두 맞으면 신청 내용과 상태를 보여 줌
import { useEffect, useState } from "react";
import { ArrowLeft, Search } from "lucide-react";
import * as Api from "./api.js";
import { Badge } from "./components/ui/badge.jsx";
import { Button, buttonVariants } from "./components/ui/button.jsx";
import { Card } from "./components/ui/card.jsx";
import { Input } from "./components/ui/input.jsx";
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
    <div className="min-h-screen bg-background">
      <header className="px-6 py-3.5 max-[800px]:px-4 border-b border-border bg-card flex items-center justify-between gap-3">
        <h1 className="m-0 text-lg sm:text-xl font-extrabold tracking-tight text-sea flex items-center gap-2">
          <span className="inline-flex items-center" aria-hidden="true">
            <span className="w-2.5 h-2.5 rounded-full bg-sea" />
            <span className="w-2 h-2 rounded-full bg-tangerine -ml-0.5 mt-1.5 ring-2 ring-card" />
            <span className="w-2 h-2 rounded-full bg-forest -ml-0.5 -mt-1 ring-2 ring-card" />
          </span>
          뛰멍쉬멍
        </h1>
        <a href="/" className={buttonVariants({ variant: "outline", size: "sm" })}>
          <ArrowLeft className="w-3.5 h-3.5" />
          코스 찾기
        </a>
      </header>

      <main className="max-w-xl mx-auto px-4 py-8 space-y-5">
        <Card className="p-6 max-w-sm mx-auto">
          <form className="flex flex-col gap-3" onSubmit={submit}>
            <h2 className="m-0 mb-1 text-lg font-bold text-foreground">내 기어 드롭 신청 조회</h2>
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

        {found && (
          <Card className="p-5 sm:p-6" role="status">
            <div className="flex flex-wrap items-center gap-2 mb-1.5">
              <h3 className="m-0 text-lg font-bold text-foreground">{found.courseName}</h3>
              <Badge variant={STATUS[found.status].variant}>{STATUS[found.status].label}</Badge>
            </div>
            <p className="m-0 mb-4 text-sm text-muted-foreground">{STATUS[found.status].text}</p>
            <dl className="grid grid-cols-[auto_1fr] gap-x-4 gap-y-2 m-0 text-sm pt-3 border-t border-border/60">
              <dt className="text-muted-foreground font-medium">장비</dt>
              <dd className="m-0 break-words">{found.items.join(", ")}</dd>
              <dt className="text-muted-foreground font-medium">받기</dt>
              <dd className="m-0 break-words">{formatAt(found.deliveryAt)} · {found.deliveryPlace}</dd>
              <dt className="text-muted-foreground font-medium">회수</dt>
              <dd className="m-0 break-words">{formatAt(found.pickupAt)} · {found.pickupPlace}</dd>
              <dt className="text-muted-foreground font-medium">신청한 때</dt>
              <dd className="m-0">{formatAt(found.createdAt)}</dd>
              <dt className="text-muted-foreground font-medium">취소·변경</dt>
              <dd className="m-0 break-words">{found.contact}</dd>
            </dl>
          </Card>
        )}
      </main>
    </div>
  );
}
