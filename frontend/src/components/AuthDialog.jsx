import { useState } from "react";
import { signInWithProvider, supabase } from "../lib/auth.js";
import Modal from "./Modal.jsx";
import { Button } from "./ui/button.jsx";
import { Input } from "./ui/input.jsx";

const TITLES = { login: "로그인", signup: "회원가입", reset: "비밀번호 찾기", newPassword: "새 비밀번호" };

/** Supabase 오류를 사람이 읽을 말로 */
function message(error) {
  const m = error?.message || "";
  if (/invalid login credentials/i.test(m)) return "이메일이나 비밀번호가 맞지 않아요.";
  if (/email not confirmed/i.test(m)) return "메일함에서 인증 링크를 먼저 눌러 주세요.";
  if (/already registered/i.test(m)) return "이미 가입한 이메일이에요. 로그인해 주세요.";
  if (/password should be/i.test(m)) return "비밀번호는 6자 이상으로 해 주세요.";
  if (/rate limit/i.test(m)) return "요청이 너무 많아요. 잠시 후 다시 시도해 주세요.";
  return "처리하지 못했어요. 잠시 후 다시 시도해 주세요.";
}

/**
 * 로그인·회원가입 창 (#122). 카카오·구글은 버튼 하나로 가입과 로그인을 함께 하고,
 * 서비스 자체 가입은 이메일·비밀번호 (가입 후 인증 메일). mode "newPassword"는 재설정 메일 링크로 들어온 경우
 */
export default function AuthDialog({ reason, initialMode = "login", onClose, onDone }) {
  const [mode, setMode] = useState(initialMode);
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");

  function go(next) {
    setMode(next);
    setError("");
    setNotice("");
  }

  async function social(provider) {
    setError("");
    try {
      await signInWithProvider(provider);
    } catch (e) {
      setError(message(e));
    }
  }

  async function submit(e) {
    e.preventDefault();
    setBusy(true);
    setError("");
    setNotice("");
    const redirectTo = location.origin + location.pathname;
    try {
      if (mode === "login") {
        const { error: err } = await supabase.auth.signInWithPassword({ email, password });
        if (err) throw err;
        onDone?.();
      } else if (mode === "signup") {
        const { data, error: err } = await supabase.auth.signUp({ email, password, options: { emailRedirectTo: redirectTo } });
        if (err) throw err;
        // 이미 가입한 이메일이면 Supabase가 오류 대신 빈 identities를 돌려줌
        if (data.user && data.user.identities?.length === 0) throw new Error("already registered");
        if (data.session) onDone?.();
        else setNotice(`${email}로 인증 메일을 보냈어요. 메일의 링크를 누르면 가입이 끝나요.`);
      } else if (mode === "reset") {
        const { error: err } = await supabase.auth.resetPasswordForEmail(email, { redirectTo });
        if (err) throw err;
        setNotice(`${email}로 비밀번호 재설정 메일을 보냈어요.`);
      } else {
        const { error: err } = await supabase.auth.updateUser({ password });
        if (err) throw err;
        onDone?.();
      }
    } catch (err) {
      setError(message(err));
    } finally {
      setBusy(false);
    }
  }

  const needsEmail = mode !== "newPassword";
  const needsPassword = mode !== "reset";

  return (
    <Modal label={TITLES[mode]} open onClose={onClose}>
      <div className="flex flex-col gap-4">
        <div>
          <h2 className="m-0 text-xl font-bold text-foreground">{TITLES[mode]}</h2>
          {reason && mode === "login" && <p className="mt-1 mb-0 text-sm text-muted-foreground">{reason}</p>}
        </div>

        {(mode === "login" || mode === "signup") && (
          <>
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
            <div className="flex items-center gap-3 text-xs text-muted-foreground" aria-hidden="true">
              <span className="h-px flex-1 bg-border" />
              또는 이메일로
              <span className="h-px flex-1 bg-border" />
            </div>
          </>
        )}

        <form onSubmit={submit} className="flex flex-col gap-2.5">
          {needsEmail && (
            <Input type="email" required autoComplete="email" placeholder="이메일" aria-label="이메일"
              value={email} onChange={(e) => setEmail(e.target.value)} />
          )}
          {needsPassword && (
            <Input type="password" required minLength={6}
              autoComplete={mode === "login" ? "current-password" : "new-password"}
              placeholder={mode === "login" ? "비밀번호" : "비밀번호 (6자 이상)"} aria-label="비밀번호"
              value={password} onChange={(e) => setPassword(e.target.value)} />
          )}
          {error && <p className="m-0 text-xs font-medium text-warn" role="alert">{error}</p>}
          {notice && <p className="m-0 rounded-lg bg-sea-light px-3 py-2 text-xs text-sea" role="status">{notice}</p>}
          <Button type="submit" disabled={busy} className="h-11">
            {busy ? "처리하는 중" : { login: "로그인", signup: "가입하기", reset: "재설정 메일 받기", newPassword: "비밀번호 바꾸기" }[mode]}
          </Button>
        </form>

        <div className="flex flex-wrap justify-center gap-x-4 gap-y-1 text-xs text-muted-foreground">
          {mode !== "login" && mode !== "newPassword" && <LinkButton onClick={() => go("login")}>로그인</LinkButton>}
          {mode !== "signup" && mode !== "newPassword" && <LinkButton onClick={() => go("signup")}>이메일로 회원가입</LinkButton>}
          {mode === "login" && <LinkButton onClick={() => go("reset")}>비밀번호 찾기</LinkButton>}
          <a href="/privacy" target="_blank" rel="noreferrer" className="hover:text-foreground hover:underline underline-offset-4">
            개인정보처리방침
          </a>
        </div>
      </div>
    </Modal>
  );
}

function LinkButton({ children, onClick }) {
  return (
    <button type="button" onClick={onClick} className="cursor-pointer underline underline-offset-2 hover:text-foreground">
      {children}
    </button>
  );
}
