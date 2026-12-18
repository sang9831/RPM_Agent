import { useState } from "react";
import { LogIn, LogOut } from "lucide-react";
import { signOut, supabase } from "../lib/auth.js";
import { Button } from "./ui/button.jsx";

/** 헤더 오른쪽 로그인 상태 (#122). 로그인 전이면 로그인 버튼, 로그인하면 프로필 사진·닉네임과 로그아웃 */
export default function AccountButton({ user, onLogin }) {
  if (!supabase) return null; // 로그인 설정이 없는 환경
  if (!user) {
    return (
      <Button type="button" variant="outline" size="sm" onClick={onLogin}>
        <LogIn className="w-3.5 h-3.5" />
        로그인
      </Button>
    );
  }
  // 카카오·구글은 닉네임과 사진을 주고, 이메일로 가입한 회원은 이메일 앞부분을 이름으로 씀
  const meta = user.user_metadata ?? {};
  const name = meta.name || meta.full_name || meta.nickname || user.email?.split("@")[0] || "회원";
  return (
    <div className="flex items-center gap-1 min-w-0">
      <span className="flex items-center gap-2 min-w-0 rounded-full border border-border bg-card/90 py-0.5 pl-0.5 pr-3 max-[800px]:pr-0.5" title={user.email || name}>
        <Avatar src={meta.avatar_url || meta.picture} name={name} />
        <span className="text-xs font-medium text-foreground truncate max-w-[8rem] max-[800px]:hidden">{name}</span>
      </span>
      <Button type="button" variant="ghost" size="icon" className="h-8 w-8" onClick={signOut} title="로그아웃" aria-label="로그아웃">
        <LogOut className="w-3.5 h-3.5" />
      </Button>
    </div>
  );
}

/** 프로필 사진. 없거나 못 불러오면 이름 첫 글자 */
function Avatar({ src, name }) {
  const [broken, setBroken] = useState(false);
  if (src && !broken) {
    return <img src={src} alt="" referrerPolicy="no-referrer" onError={() => setBroken(true)} className="w-7 h-7 rounded-full object-cover shrink-0" />;
  }
  return (
    <span aria-hidden="true" className="w-7 h-7 rounded-full bg-sea text-white grid place-items-center text-xs font-bold shrink-0">
      {[...name][0].toUpperCase()}
    </span>
  );
}
