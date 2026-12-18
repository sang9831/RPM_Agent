// 화면 설정. 값은 Vite 환경변수(frontend/.env.local, Vercel 환경변수)에서 읽습니다.
// 카카오맵 JavaScript 키는 도메인 제한이 걸린 공개 키라 화면에 둡니다.
// Claude API 키·DB 비밀번호는 절대 여기에 두지 않습니다 (서버 환경변수에만).
export const API_BASE = import.meta.env.VITE_API_BASE || "/api";
// 추천 스트림(SSE)만 쓰는 주소. Render 정적 사이트의 /api 재작성은 스트림을 모았다가 한꺼번에 줘서
// 진행 단계가 안 보임 → 백엔드로 직접 보냄 (로그인 쿠키를 안 쓰는 요청이라 주소가 달라도 됨). 기어 드롭 신청·조회도 같은 길 (#35). 비우면 API_BASE
export const CHAT_API_BASE = import.meta.env.VITE_CHAT_API_BASE || API_BASE;
export const KAKAO_JS_KEY = import.meta.env.VITE_KAKAO_JS_KEY || "";
export const JEJU_CENTER = { lat: 33.38, lng: 126.55 };
// Supabase 로그인 (#122). anon 키는 공개용이라 화면에 넣어도 됨 (권한은 서버와 RLS가 막음). 비우면 로그인 기능이 꺼짐
export const SUPABASE_URL = import.meta.env.VITE_SUPABASE_URL || "";
export const SUPABASE_ANON_KEY = import.meta.env.VITE_SUPABASE_ANON_KEY || "";
