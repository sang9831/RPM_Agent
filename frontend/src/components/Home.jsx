import { useState } from "react";
import { EXAMPLES } from "../lib/examples.js";

/** 첫 화면: 가운데 입력창 하나, 전송 버튼, 예시 문장 버튼 3개, 즐겨찾기. 보내면 추천 화면으로 넘어감 */
export default function Home({ onSend, favorites, onOpen, error }) {
  const [text, setText] = useState("");

  function submit(e) {
    e.preventDefault();
    if (text.trim()) onSend(text.trim());
  }

  return (
    <main className="home">
      <div className="home-inner">
        <h1 className="home-logo">
          <span className="home-mark" aria-hidden="true" />
          뛰멍쉬멍
        </h1>
        <p className="home-lead">제주에서 오늘 달릴 길, 한 문장으로 물어보세요</p>

        <form className="home-form" onSubmit={submit}>
          <input
            type="text"
            autoComplete="off"
            autoFocus
            aria-label="원하는 러닝 코스"
            value={text}
            onChange={(e) => setText(e.target.value)}
            placeholder="예: 내일 아침 애월 근처 바다 보며 7km"
          />
          <button type="submit" aria-label="보내기" disabled={!text.trim()}>
            <svg viewBox="0 0 24 24" width="22" height="22" aria-hidden="true">
              <path d="M5 12h13M13 6l6 6-6 6" fill="none" stroke="currentColor" strokeWidth="2.2"
                strokeLinecap="round" strokeLinejoin="round" />
            </svg>
          </button>
        </form>

        <div className="home-examples">
          {EXAMPLES.map((ex) => (
            <button key={ex} type="button" onClick={() => onSend(ex)}>{ex}</button>
          ))}
        </div>

        {error && <p className="caution" role="alert">{error}</p>}
        {favorites.length > 0 && (
          <div className="home-examples" role="group" aria-label="즐겨찾기">
            {favorites.map((f) => (
              <button key={f.query} type="button" onClick={() => onOpen(f)}>★ {f.name}</button>
            ))}
          </div>
        )}

        <p className="home-foot">제주 올레길·한라산둘레길 38개 코스 · 기상청 날씨와 일출·일몰 반영</p>
        <p className="home-link"><a href="/my-gear-drop">내 기어 드롭 신청 조회</a></p>
      </div>

      <svg className="home-wave" viewBox="0 0 1440 160" preserveAspectRatio="none" aria-hidden="true">
        <path d="M0 80 C 240 30 480 130 720 80 S 1200 30 1440 80 V160 H0 Z" />
        <path d="M0 110 C 260 70 520 150 760 110 S 1220 70 1440 110 V160 H0 Z" />
      </svg>
    </main>
  );
}
