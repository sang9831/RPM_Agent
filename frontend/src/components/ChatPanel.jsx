import { useEffect, useRef, useState } from "react";
import { ArrowUp, Check, Loader2, RotateCcw } from "lucide-react";
import { EXAMPLES } from "../lib/examples.js";
import { cn } from "../lib/utils.js";
import { Button } from "./ui/button.jsx";
import { Input } from "./ui/input.jsx";

/** 아래 패널: 날씨, 말풍선, 예시 버튼, 되묻기 답 버튼, 진행 상황, 다시 시도 버튼, (children: 추천 카드), 입력창 */
export default function ChatPanel({ messages, showExamples, answers, busy, steps = [], onRetry, onSend, header, children }) {
  const [text, setText] = useState("");
  const lastRef = useRef(null);

  useEffect(() => {
    lastRef.current?.scrollIntoView({ behavior: "smooth" });
  }, [messages]);

  function submit(e) {
    e.preventDefault();
    onSend(text);
    setText("");
  }

  return (
    <section className="flex-1 min-h-0 flex flex-col gap-3.5 px-4 py-4 sm:px-[max(16px,calc((100%-960px)/2))] overflow-y-auto max-[800px]:overflow-visible bg-card">
      {header}

      <div className="flex flex-col gap-2.5" role="log">
        {messages.map((m, i) => (
          <div
            key={i}
            ref={i === messages.length - 1 ? lastRef : null}
            className={cn(
              "max-w-[90%] sm:max-w-[82%] px-4 py-2.5 rounded-2xl text-sm leading-relaxed scroll-mt-3 max-[800px]:scroll-mt-[calc(max(34vh,200px)+12px)]",
              m.role === "user"
                ? "self-end bg-primary text-primary-foreground rounded-br-sm shadow-2xs"
                : "self-start bg-muted text-foreground border border-border/60 rounded-bl-sm",
            )}
          >
            <div className="whitespace-pre-line">{m.text}</div>
            {m.assumptions?.map((a, j) => (
              <span key={j} className="block mt-2 text-xs text-muted-foreground border-t border-border/50 pt-1.5">
                {a}
              </span>
            ))}
          </div>
        ))}
      </div>

      {showExamples && (
        <div className="flex flex-wrap gap-1.5">
          {EXAMPLES.map((ex) => (
            <Button key={ex} type="button" variant="outline" size="pill" onClick={() => onSend(ex)} className="font-normal">
              {ex}
            </Button>
          ))}
        </div>
      )}

      {answers.length > 0 && (
        <div className="flex flex-wrap gap-1.5">
          {answers.map((a) => (
            <Button
              key={a.label}
              type="button"
              variant="outline"
              size="pill"
              onClick={() => onSend(a.text)}
              className="border-sea/30 bg-sea-light/40 text-sea hover:bg-sea hover:text-white"
            >
              {a.label}
            </Button>
          ))}
        </div>
      )}

      {onRetry && (
        <div className="flex flex-wrap gap-2">
          <Button type="button" variant="outline" size="sm" onClick={onRetry} className="rounded-full">
            <RotateCcw className="w-3.5 h-3.5" />
            다시 시도
          </Button>
        </div>
      )}

      {/* 서버가 도구를 부르는 순서대로 (#24). 앞 단계는 끝난 것, 마지막이 지금 하는 일 */}
      {busy && <Working steps={steps} />}

      {children}

      <form
        onSubmit={submit}
        className="sticky bottom-0 flex items-center gap-2 pt-3 pb-1 max-[800px]:pb-2.5 mt-auto bg-gradient-to-t from-card via-card to-card/80"
      >
        <Input
          type="text"
          autoComplete="off"
          aria-label="원하는 러닝 코스"
          readOnly={busy}
          value={text}
          onChange={(e) => setText(e.target.value)}
          placeholder={busy ? "답을 준비하고 있어요" : "예: 내일 아침 애월 근처 바다 보며 7km, 신발은 빌릴래요"}
          className="h-11 rounded-full px-4 bg-background/60 focus:bg-card"
        />
        <Button type="submit" disabled={busy} className="h-11 rounded-full px-4 sm:px-5 shrink-0">
          <ArrowUp className="w-4 h-4" />
          <span>보내기</span>
        </Button>
      </form>
    </section>
  );
}

/** 끝난 단계 문구: "날씨 확인 중" → "날씨 확인", "코스 찾는 중" → "코스 찾기" */
const doneLabel = (label) => label.replace(/는 중$/, "기").replace(/ 중$/, "");

/**
 * AI가 일하는 동안의 말풍선. 점 세 개가 통통 뛰고, 지금 단계는 돌아가는 아이콘과 반짝이는 글자,
 * 끝난 단계는 체크 표시로 쌓임. 응답이 30초쯤 걸려 경과 시간도 보여 줌
 */
function Working({ steps }) {
  const [sec, setSec] = useState(0);
  useEffect(() => {
    const id = setInterval(() => setSec((s) => s + 1), 1000);
    return () => clearInterval(id);
  }, []);
  const current = steps[steps.length - 1] ?? "요청을 살펴보는 중";
  const done = steps.slice(0, -1);

  return (
    <div
      className="self-start max-w-[90%] sm:max-w-[82%] px-4 py-3 rounded-2xl rounded-bl-sm bg-muted border border-border/60 text-sm"
      role="status"
      aria-live="polite"
    >
      <div className="flex items-center gap-1.5 mb-2" aria-hidden="true">
        {[0, 150, 300].map((d) => (
          <span key={d} className="h-2 w-2 rounded-full bg-sea motion-safe:animate-bounce" style={{ animationDelay: `${d}ms` }} />
        ))}
      </div>
      <ul className="m-0 p-0 list-none flex flex-col gap-1.5">
        {done.map((label) => (
          <li key={label} className="flex items-center gap-2 text-xs text-muted-foreground">
            <Check className="w-3.5 h-3.5 text-forest shrink-0" aria-hidden="true" />
            {doneLabel(label)}
          </li>
        ))}
        <li className="flex items-center gap-2 text-xs font-semibold">
          <Loader2 className="w-3.5 h-3.5 text-sea shrink-0 motion-safe:animate-spin" aria-hidden="true" />
          <span className="working-shimmer">{current}…</span>
          <span className="ml-auto pl-3 font-normal text-muted-foreground tabular-nums">{sec}초</span>
        </li>
      </ul>
    </div>
  );
}
