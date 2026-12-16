import { useEffect, useRef, useState } from "react";

const EXAMPLES = ["일출 보며 바다 5km", "바람 없는 숲길 10km", "신발 빌려서 애월 근처 7km"];

/** 왼쪽 패널: 날씨, 말풍선, 예시 버튼, 진행 상황, (children: 추천 카드), 입력창 */
export default function ChatPanel({ messages, showExamples, busy, onSend, header, children }) {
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

      {/* TODO(#24): 서버 SSE로 실제 도구 진행 상황 표시 */}
      {busy && <div className="progress">날씨 확인 중 · 코스 찾는 중…</div>}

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
