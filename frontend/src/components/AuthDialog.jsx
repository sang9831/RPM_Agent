import { useState } from "react";
import { signInWithProvider } from "../lib/auth.js";
import Modal from "./Modal.jsx";

/**
 * 로그인 창 (#122). 카카오·구글 버튼 하나로 가입과 로그인을 함께 함.
 * 이메일 자체 가입은 뺌: Supabase 기본 메일은 인증 메일을 시간당 몇 통, 팀원 주소로만 보냄
 */
export default function AuthDialog({ reason, onClose }) {
  const [error, setError] = useState("");

  async function social(provider) {
    setError("");
    try {
      await signInWithProvider(provider);
    } catch {
      setError("로그인 창을 열지 못했어요. 잠시 후 다시 시도해 주세요.");
    }
  }

  return (
    <Modal label="로그인" open onClose={onClose}>
      <div className="flex flex-col gap-4">
        <div>
          <h2 className="m-0 text-xl font-bold text-foreground">로그인</h2>
          {reason && <p className="mt-1 mb-0 text-sm text-muted-foreground">{reason}</p>}
        </div>

        <div className="flex flex-col gap-2">
          <button
            type="button"
            onClick={() => social("kakao")}
            className="h-11 rounded-xl bg-[#FEE500] text-[#191919] text-sm font-semibold cursor-pointer hover:brightness-95 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
          >
            카카오로 계속하기
          </button>
          <button
            type="button"
            onClick={() => social("google")}
            className="h-11 rounded-xl border border-border bg-card text-foreground text-sm font-semibold cursor-pointer hover:bg-muted focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
          >
            구글로 계속하기
          </button>
        </div>
        {error && <p className="m-0 text-xs font-medium text-warn" role="alert">{error}</p>}

        <p className="m-0 text-center text-xs text-muted-foreground">
          처음이면 바로 가입돼요 ·{" "}
          <a href="/privacy" target="_blank" rel="noreferrer" className="hover:text-foreground hover:underline underline-offset-4">
            개인정보처리방침
          </a>
        </p>
      </div>
    </Modal>
  );
}
