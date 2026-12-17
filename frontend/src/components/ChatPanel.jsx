import { useEffect, useRef, useState } from "react";
import { EXAMPLES } from "../lib/examples.js";

/** 왼쪽 패널: 날씨, 말풍선, 예시 버튼, 되묻기 답 버튼, 진행 상황, (children: 추천 카드), 입력창 */
export default function ChatPanel({ messages, showExamples, answers, busy, steps = [], onSend, header, children }) {
  const [text, setText] = useState("");
  const endRef = useRef(null);

  useEffect(() => {
    endRef.current?.scrollIntoView({ behavior: "smooth" });
  }, [messages]);

  function submit(e) {
    e.preventDefault();
    onSend(text);
    setText("");
  }

  return (
    <section className="panel">
      {header}

      <div className="messages">
        {messages.map((m, i) => (
          <div key={i} className={`msg ${m.role}`}>
            {m.text}
            {m.assumptions?.map((a, j) => (
              <span key={j} className="assumption">{a}</span>
            ))}
          </div>
        ))}
        <div ref={endRef} />
      </div>

      {showExamples && (
        <div className="examples">
          {EXAMPLES.map((ex) => (
            <button key={ex} type="button" onClick={() => onSend(ex)}>{ex}</button>
          ))}
        </div>
      )}

      {answers.length > 0 && (
        <div className="examples">
          {answers.map((a) => (
            <button key={a.label} type="button" onClick={() => onSend(a.text)}>{a.label}</button>
          ))}
        </div>
      )}

      {/* 서버가 도구를 부르는 순서대로 (#24). 앞 단계는 끝난 것, 마지막이 지금 하는 일 */}
      {busy && (
        <div className="progress" aria-live="polite">
          {steps.length === 0 ? "요청을 살펴보는 중…" : `${steps.join(" · ")}…`}
        </div>
      )}

      {children}

      <form className="chat-form" onSubmit={submit}>
        <input
          type="text"
          autoComplete="off"
          value={text}
          onChange={(e) => setText(e.target.value)}
          placeholder="예: 내일 아침 애월 근처 바다 보며 7km, 신발은 빌릴래요"
        />
        <button type="submit" disabled={busy}>보내기</button>
      </form>
    </section>
  );
}
