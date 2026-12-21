import { useState } from "react";
import { X } from "lucide-react";
import { Button } from "./ui/button.jsx";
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
        <div className="flex items-start gap-2">
          <div className="flex-1">
            <h2 className="m-0 text-xl font-bold text-foreground">로그인</h2>
            {reason && <p className="mt-1 mb-0 text-sm text-muted-foreground">{reason}</p>}
          </div>
          <Button type="button" variant="ghost" size="icon" aria-label="닫기" onClick={onClose} className="-mt-1.5 -mr-2 shrink-0">
            <X className="w-5 h-5" />
          </Button>
        </div>

        <div className="flex flex-col gap-2">
          <button
            type="button"
            onClick={() => social("kakao")}
            className="flex h-11 items-center justify-center gap-2 rounded-xl bg-[#FEE500] text-[#191919] text-sm font-semibold cursor-pointer hover:brightness-95 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
          >
            <KakaoIcon />
            카카오로 계속하기
          </button>
          <button
            type="button"
            onClick={() => social("google")}
            className="flex h-11 items-center justify-center gap-2 rounded-xl border border-border bg-card text-foreground text-sm font-semibold cursor-pointer hover:bg-muted focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
          >
            <GoogleIcon />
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

// 각 서비스 로그인 버튼 안내에 맞춘 로고
function KakaoIcon() {
  return (
    <svg width="18" height="18" viewBox="0 0 24 24" aria-hidden="true">
      <path fill="#191919" d="M12 3C6.48 3 2 6.48 2 10.78c0 2.79 1.88 5.24 4.7 6.61l-.96 3.5c-.08.3.26.55.52.37l4.17-2.77c.51.06 1.03.09 1.57.09 5.52 0 10-3.48 10-7.8S17.52 3 12 3z" />
    </svg>
  );
}

function GoogleIcon() {
  return (
    <svg width="18" height="18" viewBox="0 0 48 48" aria-hidden="true">
      <path fill="#EA4335" d="M24 9.5c3.54 0 6.71 1.22 9.21 3.6l6.85-6.85C35.9 2.38 30.47 0 24 0 14.62 0 6.51 5.38 2.56 13.22l7.98 6.19C12.43 13.72 17.74 9.5 24 9.5z" />
      <path fill="#4285F4" d="M46.98 24.55c0-1.57-.15-3.09-.38-4.55H24v9.02h12.94c-.58 2.96-2.26 5.48-4.78 7.18l7.73 6c4.51-4.18 7.09-10.36 7.09-17.65z" />
      <path fill="#FBBC05" d="M10.53 28.59c-.48-1.45-.76-2.99-.76-4.59s.27-3.14.76-4.59l-7.98-6.19C.92 16.46 0 20.12 0 24c0 3.88.92 7.54 2.56 10.78l7.97-6.19z" />
      <path fill="#34A853" d="M24 48c6.48 0 11.93-2.13 15.89-5.81l-7.73-6c-2.15 1.45-4.92 2.3-8.16 2.3-6.26 0-11.57-4.22-13.47-9.91l-7.98 6.19C6.51 42.62 14.62 48 24 48z" />
    </svg>
  );
}
