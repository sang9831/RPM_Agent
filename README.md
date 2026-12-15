# 달리는 제주 (가제) — 제주 자연 맞춤 러닝 코스 추천 AI

> 제주 콘텐츠 AI 부트캠프 · 러너패스 RPM 기업과제

채팅창에 원하는 거리·풍경·시간대를 한 문장으로 말하면, AI 에이전트가 날씨와 코스 데이터를 직접 조회해
제주 올레길·한라산둘레길(공공데이터 38개 코스) 중에서 러닝 코스를 골라 지도에 보여 주고,
러너패스 RPM의 러닝 스테이션 안내와 기어 드롭 신청까지 한 화면에서 이어 주는 웹 서비스입니다.

## 구조

```
RPM_Agent/
├── frontend/              # 화면 (React + Vite, Vercel 배포)
│   ├── index.html
│   ├── vite.config.js     # 개발 서버 3000번, /api → localhost:8080 프록시
│   └── src/
│       ├── App.jsx        # 화면 흐름과 상태 (채팅 → 카드·지도 → 상세 → 기어 드롭)
│       ├── api.js, config.js
│       ├── lib/cautions.js
│       └── components/    # ChatPanel, CourseCards, KakaoMap, DetailDialog, GearDropDialog ...
├── backend/               # 서버 (Spring Boot, Oracle Cloud 배포)
│   └── src/main/java/com/rpm/jejurun/
│       ├── agent/         # 에이전트 루프, 도구 레지스트리, 안전장치
│       │   └── tools/     # geocode_place, search_courses, get_weather ... 9개 도구
│       ├── chat/          # POST /api/chat
│       ├── course/        # 코스 데이터 (courses.json → 추후 Supabase)
│       ├── geardrop/      # POST /api/gear-drops (RPM 신청 요청)
│       ├── rpm/           # 러닝 스테이션·장비 예시 데이터
│       └── config/
├── data/
│   ├── raw/               # 길관광정보 CSV, GPX 38개 원본 (git 제외)
│   ├── courses.sample.json
│   ├── rpm.sample.json
│   └── scripts/build_courses.py   # CSV + GPX → courses.json
└── db/schema.sql          # Supabase (PostgreSQL + PostGIS) 스키마
```

## 에이전트 흐름

```
사용자 문장 → ChatController → AgentService (Claude API tool use 루프, 최대 15회 호출)
   ├─ get_weather → 특보면 서버가 즉시 루프 중단, 안내만 반환
   ├─ geocode_place / search_courses / get_sun_times / score_courses
   ├─ cut_route (GPX 구간 자르기) / find_station
   └─ suggest_gear / draft_gear_drop (초안까지만, 신청은 사용자가 버튼으로)
최종 답(JSON) → 코스 ID가 목록에 있는지 검증 → 금지 표현 검사 → 화면
```

## 실행

### 백엔드

필요: JDK 25 (Spring Boot 4.2). Gradle은 래퍼(`gradlew`)가 받아 오므로 따로 설치하지 않아도 됩니다.

```powershell
cd backend
copy ..\.env.example .env   # 값 채우기
.\gradlew.bat bootRun
```

Claude API 인증: `ANTHROPIC_API_KEY` 환경변수 (서버 환경변수에만 보관, 화면에는 절대 두지 않음).

### 프론트엔드

필요: Node.js LTS.

```powershell
cd frontend
copy .env.example .env.local   # VITE_KAKAO_JS_KEY 채우기
npm install
npm run dev                    # http://localhost:3000
```

개발 중에는 `/api` 요청을 Vite가 `localhost:8080`(백엔드)으로 넘기므로 `VITE_API_BASE`는 비워 둡니다.
배포(Vercel)는 루트 디렉터리를 `frontend`, 프레임워크를 Vite로 두고, 환경변수 `VITE_API_BASE`(서버 HTTPS 주소 + `/api`)와 `VITE_KAKAO_JS_KEY`를 넣습니다.
`VITE_`로 시작하는 값은 빌드 결과에 그대로 들어가므로 비밀값은 넣지 않습니다.

## 현재 상태 (뼈대)

- [x] 화면 레이아웃, 채팅·카드·지도·기어 드롭 폼
- [x] 에이전트 루프, 도구 9개 인터페이스, 안전장치(호출 제한·중복 호출·특보 중단·코스 ID 검증·금지 표현)
- [x] 기어 드롭 신청 API (메모리 저장)
- [ ] 공공데이터 CSV/GPX → courses.json 변환 완성
- [ ] 기상청 단기예보·특보, 천문연구원 출몰시각 API 연동
- [ ] 카카오 로컬 API(geocode) 연동
- [ ] Supabase(PostGIS) 연결, 근처 코스 ST_Distance
- [ ] RPM 담당자 알림 채널 (RPM과 합의 후)

RPM 서비스(러닝 스테이션, 기어 드롭)는 준비 중이라 모든 RPM 데이터는 **예시 데이터**입니다.
