// 로그인 (#122). 회원가입·로그인은 Supabase Auth(카카오·구글·이메일)와 브라우저가 직접 하고,
// 서버에는 로그인 토큰만 Authorization 헤더로 보냄
import { createClient } from "@supabase/supabase-js";
import { useEffect, useState } from "react";
import { SUPABASE_ANON_KEY, SUPABASE_URL } from "../config.js";

export const supabase = SUPABASE_URL && SUPABASE_ANON_KEY ? createClient(SUPABASE_URL, SUPABASE_ANON_KEY) : null;

/** 카카오·구글 로그인 창이 돌아오는 주소. 이 주소로 열린 창은 로그인만 마치고 닫힘 (main.jsx) */
const POPUP_RETURN = "/?auth=popup";
export const isAuthPopup = () => Boolean(window.opener) && new URLSearchParams(location.search).get("auth") === "popup";

/** 팝업이 막혀 페이지 전체가 로그인하고 돌아왔는데 실패한 경우 (주소에 error가 붙어 옴) */
const oauthFailed = () =>
  ["?", "#"].some((c) => new URLSearchParams((c === "?" ? location.search : location.hash).slice(1)).has("error"));

/** 지금 로그인 토큰. 없으면 null (만료가 가까우면 Supabase가 새로 받아 줌) */
export async function accessToken() {
  if (!supabase) return null;
  const { data } = await supabase.auth.getSession();
  return data.session?.access_token ?? null;
}

/**
 * 로그인 상태. recovery는 비밀번호 재설정 메일의 링크로 들어온 상태 (새 비밀번호를 받아야 함).
 * 카카오·구글은 작은 창에서 로그인하므로, 그 창이 저장한 로그인을 storage 이벤트로 받아 옴
 */
export function useAuth() {
  const [session, setSession] = useState(null);
  const [ready, setReady] = useState(!supabase);
  const [recovery, setRecovery] = useState(false);
  const [failed] = useState(() => Boolean(supabase) && !isAuthPopup() && oauthFailed());

  useEffect(() => {
    if (!supabase) return;
    supabase.auth.getSession().then(({ data }) => {
      setSession(data.session);
      setReady(true);
      // 로그인하고 돌아온 주소(?auth=popup, 에러)를 지워 새로고침·공유 때 남지 않게 함
      if (location.search.includes("auth=popup") || failed) history.replaceState(null, "", location.pathname);
    });
    const { data } = supabase.auth.onAuthStateChange((event, s) => {
      setSession(s);
      if (event === "PASSWORD_RECOVERY") setRecovery(true);
    });
    const onStorage = (e) => {
      if (e.key?.startsWith("sb-")) supabase.auth.getSession().then(({ data: d }) => setSession(d.session));
    };
    window.addEventListener("storage", onStorage);
    return () => {
      data.subscription.unsubscribe();
      window.removeEventListener("storage", onStorage);
    };
  }, []);

  return { session, user: session?.user ?? null, ready, failed, recovery, endRecovery: () => setRecovery(false) };
}

/**
 * 카카오·구글 로그인. 지금 페이지(추천 결과)를 잃지 않게 작은 창에서 로그인함.
 * 창은 클릭 순간에 먼저 열어야 브라우저가 막지 않음
 */
export async function signInWithProvider(provider) {
  const popup = window.open("", "auth", "width=480,height=720");
  const { data, error } = await supabase.auth.signInWithOAuth({
    provider,
    options: { redirectTo: location.origin + POPUP_RETURN, skipBrowserRedirect: !!popup },
  });
  if (error) {
    popup?.close();
    throw error;
  }
  if (popup) popup.location.href = data.url;
}

export const signOut = () => supabase.auth.signOut();
