// 카카오·구글 로그인 작은 창이 돌아오는 화면 (#122). Supabase가 주소의 로그인 정보를 저장하면 창을 닫음.
// 원래 창은 저장된 로그인을 storage 이벤트로 받아 감 (lib/auth.js useAuth)
import { useEffect, useState } from "react";
import { supabase } from "./lib/auth.js";

export default function AuthPopup() {
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    const params = new URLSearchParams(location.hash.slice(1) || location.search);
    if (params.get("error")) {
      setFailed(true);
      return;
    }
    const { data } = supabase.auth.onAuthStateChange((event, session) => {
      if (session) window.close();
    });
    const timer = setTimeout(() => setFailed(true), 10_000);
    return () => {
      data.subscription.unsubscribe();
      clearTimeout(timer);
    };
  }, []);

  return (
    <main className="min-h-screen grid place-items-center p-6 text-center text-sm text-muted-foreground">
      {failed ? (
        <div className="flex flex-col gap-3 items-center">
          <p className="m-0">로그인하지 못했어요. 이 창을 닫고 다시 시도해 주세요.</p>
          <button type="button" onClick={() => window.close()} className="underline cursor-pointer">창 닫기</button>
        </div>
      ) : (
        <p className="m-0">로그인하는 중이에요. 잠시 후 이 창이 닫혀요.</p>
      )}
    </main>
  );
}
