// 화면 설정. 값은 Vite 환경변수(frontend/.env.local, Vercel 환경변수)에서 읽습니다.
// 카카오맵 JavaScript 키는 도메인 제한이 걸린 공개 키라 화면에 둡니다.
// Claude API 키·DB 비밀번호는 절대 여기에 두지 않습니다 (서버 환경변수에만).
export const API_BASE = import.meta.env.VITE_API_BASE || "/api";
export const KAKAO_JS_KEY = import.meta.env.VITE_KAKAO_JS_KEY || "";
export const JEJU_CENTER = { lat: 33.38, lng: 126.55 };
