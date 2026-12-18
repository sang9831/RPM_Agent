import { useState } from "react";
import { AlertCircle, ArrowRight, PackageSearch, Star } from "lucide-react";
import { EXAMPLES } from "../lib/examples.js";
import { Button } from "./ui/button.jsx";

/** 첫 화면: 가운데 입력창 하나, 전송 버튼, 예시 문장 버튼 3개, 즐겨찾기. 보내면 추천 화면으로 넘어감 */
export default function Home({ onSend, favorites, onOpen, error, account, loggedIn }) {
  const [text, setText] = useState("");

  function submit(e) {
    e.preventDefault();
    if (text.trim()) onSend(text.trim());
  }

  return (
    <main className="relative min-h-screen grid place-items-center px-5 pt-8 pb-36 overflow-hidden bg-gradient-to-br from-[#e7f9fa] via-[#fbf8f1] to-[#ddf2f5]">
      <div
        aria-hidden="true"
        className="pointer-events-none absolute -top-32 left-1/2 -translate-x-1/2 h-80 w-[42rem] rounded-full bg-[#24b4b8]/12 blur-3xl"
      />

      {account && <div className="absolute top-4 right-4 z-20 max-[800px]:top-3 max-[800px]:right-3">{account}</div>}

      <div className="relative z-10 w-full max-w-2xl text-center">
        <div className="flex justify-center mb-3">
          <div className="inline-flex items-center gap-2 rounded-full border border-forest/25 bg-white/85 px-3.5 py-1 text-xs font-medium text-foreground shadow-2xs backdrop-blur-xs">
            <span className="h-2 w-2 rounded-full bg-forest" aria-hidden="true" />
            제주 올레길 · 한라산둘레길 38개 코스
          </div>
        </div>

        <h1 className="m-0 flex justify-center">
          <img
            src="/logo-jeju.png"
            alt="뛰멍쉬멍"
            className="h-28 sm:h-36 w-auto object-contain drop-shadow-sm select-none"
          />
        </h1>
        <p className="mt-2 mb-7 text-base sm:text-lg text-muted-foreground text-balance">
          제주에서 오늘 달릴 길, 한 문장으로 물어보세요
        </p>

        <form
          onSubmit={submit}
          className="flex items-center gap-2 p-2 pl-5 bg-white border border-sea/20 rounded-full shadow-[0_10px_35px_rgba(20,125,140,0.12)] transition-all focus-within:border-sea focus-within:shadow-[0_10px_35px_rgba(20,125,140,0.20)]"
        >
          <input
            type="text"
            autoComplete="off"
            autoFocus
            aria-label="원하는 러닝 코스"
            value={text}
            onChange={(e) => setText(e.target.value)}
            placeholder="예: 내일 아침 애월 근처 바다 보며 7km"
            className="ios-input-safe flex-1 min-w-0 border-0 outline-0 bg-transparent text-base sm:text-[17px] text-foreground py-2.5 placeholder:text-muted-foreground/60"
          />
          <Button
            type="submit"
            size="icon"
            aria-label="보내기"
            disabled={!text.trim()}
            className="h-11 w-11 sm:h-12 sm:w-12 shrink-0 rounded-full shadow-sm bg-tangerine hover:bg-tangerine/90 text-white"
          >
            <ArrowRight className="w-5 h-5" />
          </Button>
        </form>

        <div className="flex flex-wrap justify-center gap-2 mt-5">
          {EXAMPLES.map((ex) => (
            <Button
              key={ex}
              type="button"
              variant="outline"
              size="pill"
              onClick={() => onSend(ex)}
              className="h-auto py-2 px-4 text-sm font-normal bg-white/90 hover:bg-sea-light/60 hover:text-sea hover:border-sea/40 shadow-2xs"
            >
              {ex}
            </Button>
          ))}
        </div>

        {error && (
          <p
            role="alert"
            className="mt-4 inline-flex items-center gap-1.5 rounded-xl border border-warn/25 bg-warn-light px-3.5 py-2 text-sm text-warn"
          >
            <AlertCircle className="w-4 h-4 shrink-0" />
            {error}
          </p>
        )}

        {favorites.length > 0 && (
          <div className="flex flex-wrap justify-center gap-2 mt-4" role="group" aria-label="즐겨찾기">
            {favorites.map((f) => (
              <Button
                key={f.query}
                type="button"
                variant="outline"
                size="pill"
                onClick={() => onOpen(f)}
                className="h-auto py-1.5 px-3.5 text-xs font-medium bg-white/90 border-amber-300/70 text-foreground hover:bg-amber-50 hover:border-amber-400"
              >
                <Star className="w-3.5 h-3.5 fill-amber-400 text-amber-500" />
                {f.name}
              </Button>
            ))}
          </div>
        )}

        <p className="mt-10 text-xs sm:text-[13px] text-muted-foreground text-balance">
          기상청 단기예보와 일출·일몰 시각을 반영해 안전한 코스를 추천해요
        </p>
        {/* 내 신청은 로그인해야 볼 수 있어서 로그인했을 때만 (#122) */}
        {loggedIn && (
          <p className="mt-3">
            <a
              href="/my-gear-drop"
              className="inline-flex items-center gap-1.5 text-xs sm:text-[13px] font-medium text-sea hover:underline underline-offset-4"
            >
              <PackageSearch className="w-3.5 h-3.5" />
              내 기어 드롭 신청
            </a>
          </p>
        )}
        <p className={loggedIn ? "mt-2" : "mt-3"}>
          <a href="/privacy" className="text-[11px] text-muted-foreground hover:underline underline-offset-4">
            개인정보처리방침
          </a>
        </p>
      </div>

      <svg
        className="pointer-events-none absolute left-0 right-0 bottom-0 w-full h-36"
        viewBox="0 0 1440 160"
        preserveAspectRatio="none"
        aria-hidden="true"
      >
        <path d="M0 80 C 240 30 480 130 720 80 S 1200 30 1440 80 V160 H0 Z" className="fill-[#24b4b8]/14" />
        <path d="M0 110 C 260 70 520 150 760 110 S 1220 70 1440 110 V160 H0 Z" className="fill-sea/20" />
      </svg>
    </main>
  );
}
