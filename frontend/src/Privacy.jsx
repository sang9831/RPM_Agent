// 개인정보처리방침 (#122): /privacy. 구글 로그인 앱 게시에 공개 방침 주소가 필요함
import { useEffect } from "react";
import { ArrowLeft } from "lucide-react";
import { buttonVariants } from "./components/ui/button.jsx";
import { Card } from "./components/ui/card.jsx";

const CONTACT = "tjfl9831@gmail.com";

const SECTIONS = [
  ["수집하는 정보", [
    "회원가입·로그인: 이메일 주소. 카카오는 닉네임과 프로필 사진(동의한 경우), 구글은 이메일·이름·프로필 사진. 비밀번호는 받지 않습니다.",
    "기어 드롭 신청: 이름, 연락처, 받을·회수할 장소와 시간, 신청한 장비와 사이즈.",
    "코스 추천 대화: 입력한 문장은 추천을 만들기 위해 AI 모델(Anthropic Claude 또는 Google Gemini)에 보내며 따로 저장하지 않습니다.",
    "즐겨찾기, 페이스, 장비 사이즈는 이 브라우저(localStorage)에만 저장되고 서버로 보내지 않습니다.",
  ]],
  ["이용 목적", [
    "회원 확인과 관리자 권한 확인.",
    "기어 드롭 신청 접수·확인·연락.",
    "코스 추천 답변 생성.",
  ]],
  ["보관 기간", [
    "이 서비스는 시연용입니다. 기어 드롭 신청 정보는 시연이 끝나면 삭제합니다.",
    "회원 정보는 탈퇴를 요청하면 지체 없이 삭제합니다.",
  ]],
  ["처리를 맡기는 곳", [
    "Supabase: 로그인과 데이터베이스.",
    "Render: 웹사이트와 서버 운영.",
    "카카오: 로그인과 지도.",
    "Google: 로그인.",
    "Anthropic, Google: 코스 추천 AI.",
  ]],
  ["이용자의 권리", [
    "내 정보 열람, 정정, 삭제(탈퇴)를 아래 연락처로 요청할 수 있습니다.",
    "카카오·구글 연결은 각 계정 설정에서 언제든 끊을 수 있습니다.",
  ]],
];

export default function Privacy() {
  useEffect(() => {
    const prev = document.title;
    document.title = "개인정보처리방침 · 뛰멍쉬멍";
    return () => { document.title = prev; };
  }, []);

  return (
    <div className="min-h-screen bg-background">
      <header className="px-6 py-2 max-[800px]:px-4 border-b border-border bg-card flex items-center justify-between gap-3">
        <h1 className="m-0 flex items-center shrink-0">
          <img src="/logo-jeju.png" alt="뛰멍쉬멍" className="h-9 sm:h-10 w-auto object-contain select-none" />
        </h1>
        <a href="/" className={buttonVariants({ variant: "outline", size: "sm" })}>
          <ArrowLeft className="w-3.5 h-3.5" />
          코스 찾기
        </a>
      </header>

      <main className="max-w-2xl mx-auto px-4 py-8">
        <Card className="p-6 flex flex-col gap-5">
          <div>
            <h2 className="m-0 text-lg font-bold text-foreground">개인정보처리방침</h2>
            <p className="m-0 mt-1 text-xs text-muted-foreground">시행일 2026년 12월 18일</p>
          </div>
          {SECTIONS.map(([title, items]) => (
            <section key={title} className="flex flex-col gap-1.5">
              <h3 className="m-0 text-sm font-bold text-foreground">{title}</h3>
              <ul className="m-0 pl-5 list-disc flex flex-col gap-1 text-sm text-muted-foreground">
                {items.map((t) => <li key={t}>{t}</li>)}
              </ul>
            </section>
          ))}
          <section className="flex flex-col gap-1.5">
            <h3 className="m-0 text-sm font-bold text-foreground">문의</h3>
            <p className="m-0 text-sm text-muted-foreground">
              개인정보 관련 문의와 삭제 요청: <a className="underline" href={`mailto:${CONTACT}`}>{CONTACT}</a>
            </p>
          </section>
        </Card>
      </main>
    </div>
  );
}
