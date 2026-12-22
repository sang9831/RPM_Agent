# 뛰멍쉬멍 — 제주 자연 맞춤 러닝 코스 추천 AI

> 제주 콘텐츠 AI 부트캠프 · 러너패스 RPM 기업과제

채팅창에 원하는 거리·풍경·시간대를 한 문장으로 말하면, AI 에이전트가 날씨와 코스 데이터를 직접 조회해
제주 올레길·한라산둘레길(공공데이터 38개 코스) 중에서 러닝 코스를 골라 지도에 보여 주고,
러너패스 RPM의 러닝 스테이션 안내와 기어 드롭 신청까지 한 화면에서 이어 주는 웹 서비스입니다.

## 주요 기능

- **한 문장 추천**: "애월에서 일몰 보며 5km" 같은 말을 AI 에이전트(Claude 또는 Gemini)가 도구를 불러 처리하고, 코스 카드·지도·추천 이유를 스트림(SSE)으로 보여 줌. 데스크톱은 왼쪽 지도·오른쪽 채팅, 모바일은 위 지도·아래 채팅
- **구간 자르기**: 긴 올레 코스에서 원하는 거리만큼 GPX 구간을 잘라 지도에 표시, 페이스 기준 예상 시간 안내
- **날씨·일몰 반영**: 기상청 단기예보·특보, 천문연구원 출몰시각. 특보면 추천을 멈추고 안내만 (24시간 뒤부터 출발이면 추천하고 경고)
- **러닝 스테이션·기어 드롭**: 코스 근처 RPM 스테이션 안내, 짐 맡기기 신청(장소 검색 포함), 로그인하면 내 신청 목록
- **회원가입·로그인**: 카카오, 구글 (Supabase Auth). 기어 드롭 신청은 로그인 후
- **관리자 페이지**: 기어 드롭 신청 확인·확정·취소·삭제 (`admin` 역할 계정만)
- **개인정보처리방침**: `/privacy`
- **즐겨찾기·공유 링크**: 구간까지 그대로 여는 링크, 장비 사이즈 저장
- **AI 코스 소개글**: 38개 코스 소개글을 검수해 상세 화면에 표시

## 기술 스택

| 영역 | 사용 |
| --- | --- |
| 화면 | React 19, Vite 8, Tailwind CSS 4, 카카오맵 JavaScript SDK |
| 서버 | Java 25, Spring Boot 4.2, Claude API / Gemini API (tool use) |
| 데이터 | 공공데이터(길관광정보 CSV), GPX(일부 구간은 카카오맵 올레 표시로 보정), OpenStreetMap, Supabase(PostgreSQL + PostGIS) 또는 `courses.json` |
| 배포 | Docker, GHCR, Render(무료 플랜) 또는 서버 한 대(Caddy, blue-green), GitHub Actions |

## 구조

```
RPM_Agent/
├── frontend/              # 화면 (React + Vite)
│   ├── vite.config.js     # 개발 서버 3000번, /api → localhost:8080 프록시
│   └── src/
│       ├── App.jsx        # 화면 흐름과 상태 (홈 → 채팅 → 카드·지도 → 상세 → 기어 드롭)
│       ├── Admin.jsx      # /admin 관리자 페이지
│       ├── MyGearDrop.jsx # /my-gear-drop 내 신청 목록
│       ├── Privacy.jsx    # /privacy 개인정보처리방침
│       ├── AuthPopup.jsx  # 카카오·구글 로그인 창
│       ├── api.js, config.js
│       ├── lib/           # 로그인, 주의 문구, 페이스, 구간, 즐겨찾기 저장 등
│       └── components/    # Home, ChatPanel, CourseCards, KakaoMap, DetailDialog, GearDropDialog ...
├── backend/               # 서버 (Spring Boot)
│   └── src/main/java/com/rpm/jejurun/   # 기능별 폴더. 여러 종류가 섞이면 안에서 controller/ service/ repository/ dto/ domain/ util/ 등으로 나눔
│       ├── agent/         # 에이전트
│       │   ├── service/   # 에이전트 루프(AgentService), 안전장치, 소개 문구
│       │   ├── dto/       # 실행 결과, 직전 턴 요약
│       │   ├── llm/       # Claude·Gemini 클라이언트
│       │   └── tools/     # 도구 인터페이스·레지스트리, geocode_place, search_courses, get_weather ... 9개 도구
│       ├── auth/          # 로그인 확인 (controller: /api/me, config: 보안 설정, service: 관리자 역할)
│       ├── chat/          # POST /api/chat/stream (SSE)
│       ├── course/        # 코스 데이터 (controller: GET /api/courses, domain, repository, service: DB 업로드, util: 거리·지명)
│       ├── geardrop/      # 기어 드롭 (controller: /api/gear-drops 신청·내 신청 목록, service, dto)
│       ├── admin/         # /api/admin/gear-drops 관리자 API
│       ├── weather/       # 기상청 예보·특보, 출몰시각 (service, util: 격자 변환)
│       ├── place/         # 카카오 장소 검색
│       ├── rpm/           # 러닝 스테이션·장비 예시 데이터
│       ├── external/      # 외부 API 호출 공통
│       ├── health/        # GET /api/health
│       └── config/        # CORS·DB·AI 모델 설정 (properties: 설정값, util: 반복 요청 제한·사용자 IP)
├── data/
│   ├── raw/               # 길관광정보 CSV, GPX 38개 원본 (git 제외)
│   ├── courses.json       # 화면·서버가 쓰는 코스 데이터
│   ├── course_intros.json, course_tags.csv   # 소개글, 직접 분류한 태그
│   ├── olle*.json         # 옛 GPX와 다른 올레 구간을 지금 경로로 바꾸는 좌표
│   ├── rpm.sample.json
│   └── scripts/           # build_courses.py(CSV + GPX → courses.json), check_courses.py 등
├── db/                    # schema.sql(코스·기어 드롭 테이블), auth.sql(로그인 역할)
├── eval/                  # 에이전트 엣지 케이스 평가 (실제 모델 호출)
├── deploy/                # 서버 한 대 배포 (compose, Caddy, deploy.sh)
├── render.yaml            # Render 배포 설정
├── scripts/survey/        # 설문 결과 리포트 만들기
└── docs/                  # 기획서, 기능목록, 화면목록, 배포, 개선기록, 발표 자료 등
```

## 에이전트 흐름

```
사용자 문장 → ChatController → AgentService (Claude·Gemini tool use 루프, 최대 15회 호출)
   ├─ get_weather → 특보면 서버가 즉시 루프 중단, 안내만 반환 (24시간 뒤부터 출발이면 경고를 붙이고 계속)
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
copy .env.example .env      # 값 채우기 (아래 "환경변수" 표)
.\gradlew.bat bootRun
.\gradlew.bat test          # API 키 없이 실행됨 (Claude는 가짜 클라이언트로 대체)
```

`backend/.env`는 `bootRun`을 실행한 폴더(backend)에서 읽습니다. 같은 이름의 OS 환경변수가 있으면 그 값이 우선입니다.

### 프론트엔드

필요: Node.js LTS.

```powershell
cd frontend
copy .env.example .env.local   # VITE_KAKAO_JS_KEY 채우기
npm install
npm run dev                    # http://localhost:3000
```

개발 중에는 `/api` 요청을 Vite가 `localhost:8080`(백엔드)으로 넘기므로 `VITE_API_BASE`는 비워 둡니다.
배포 때는 환경변수 `VITE_API_BASE`(서버 HTTPS 주소 + `/api`)와 `VITE_KAKAO_JS_KEY`를 넣습니다 ([docs/배포.md](docs/배포.md)).
`VITE_`로 시작하는 값은 빌드 결과에 그대로 들어가므로 비밀값은 넣지 않습니다.

## 환경변수

원칙: **API 키와 비밀번호는 서버 환경변수에만 둡니다.** 화면에는 공개돼도 되는 값(서버 주소, 도메인 제한을 건 카카오맵 JavaScript 키)만 둡니다.
`VITE_`로 시작하는 값은 빌드된 JS에 그대로 들어가 누구나 볼 수 있습니다.

### 서버 (`backend/.env` 또는 OS 환경변수, 예시: [backend/.env.example](backend/.env.example))

| 이름 | 필요 | 용도 | 발급처 |
| --- | --- | --- | --- |
| `ANTHROPIC_API_KEY` | 에이전트 키 (이것 또는 `GEMINI_API_KEY`) | 에이전트(Claude API, 유료). 둘 다 없으면 `/api/chat` 실패 | [Claude Console](https://console.anthropic.com/) → API Keys |
| `GEMINI_API_KEY` | 에이전트 키 (이것 또는 `ANTHROPIC_API_KEY`) | 에이전트(Google Gemini API, 무료 티어 있음). 이 키만 있으면 자동으로 Gemini 사용. 무료 티어는 호출 횟수 제한이 있고 입력이 Google 서비스 개선에 쓰일 수 있음 | [Google AI Studio](https://aistudio.google.com/) → Get API key |
| `AGENT_PROVIDER` | 선택 (기본: 키가 있는 쪽) | 에이전트 AI 고르기: `anthropic` 또는 `gemini`. 두 키가 다 있으면 기본은 `anthropic` | — |
| `GEMINI_MODEL` | 선택 (기본 `gemini-3.5-flash-lite`) | Gemini 모델 이름 | — |
| `GEMINI_THINKING_LEVEL` | 선택 (기본 `low`) | Gemini 생각 수준 (minimal, low, medium, high) | — |
| `GEMINI_TEMPERATURE` | 선택 (기본: 모델 기본값) | Gemini 샘플링 온도. Gemini 3.x는 기본값 유지 권장 | — |
| `DATA_GO_KR_SERVICE_KEY` | 날씨·일몰 기능 | 기상청 단기예보·기상특보, 한국천문연구원 출몰시각 조회 (`get_weather`, `get_sun_times`) | [공공데이터포털](https://www.data.go.kr/)에서 각 API 활용신청 → 마이페이지의 일반 인증키(Decoding). 키 하나로 세 API 모두 사용 |
| `KAKAO_REST_API_KEY` | 장소 검색 | 카카오 로컬 키워드 검색으로 장소 이름 → 좌표 (`geocode_place`) | [Kakao Developers](https://developers.kakao.com/) → 내 애플리케이션 → 앱 키의 REST API 키 |
| `FRONTEND_ORIGIN` | 선택 (기본 `http://localhost:3000`) | CORS 허용 화면 주소. 배포 때 화면 주소로 | — |
| `DATA_DIR` | 선택 (기본 `../data`) | `courses.json`·`rpm.sample.json`이 있는 폴더 | — |
| `SUPABASE_DB_URL`, `SUPABASE_DB_USER`, `SUPABASE_DB_PASSWORD` | 선택 (없으면 `courses.json`) | 코스 데이터 DB (PostgreSQL + PostGIS). 아래 "DB 연결" 참고 | [Supabase](https://supabase.com/) → 프로젝트 → Connect |
| `SUPABASE_URL` | 로그인 (없으면 로그인 불가) | 로그인 토큰을 확인할 Supabase 프로젝트 주소. 아래 "로그인과 관리자" 참고 | Supabase → Project Settings → API의 Project URL |
| `CLIENT_IP_HEADER` | 선택 | 반복 요청 제한에 쓸 사용자 IP 헤더. 비우면 접속 주소. Render에서는 `True-Client-IP` ([docs/배포.md](docs/배포.md)). `backend/.env`로는 읽히지 않고 OS 환경변수로만 넣음. 프록시가 덮어써 주지 않는 곳에서 넣으면 가짜 IP로 제한을 피할 수 있음 | — |

#### DB 연결 (Supabase)

1. Supabase에서 프로젝트를 만들고(지역은 Seoul), **Connect → Session pooler**의 호스트·사용자·비밀번호를 `backend/.env`에 넣습니다. Direct connection은 IPv6 전용이라 접속되지 않을 수 있습니다.
2. 테이블을 만들고 코스를 올립니다. `courses.json`을 다시 만들 때마다 실행하고, 떠 있는 서버는 다시 시작합니다.
   ```
   cd backend
   gradlew.bat bootRun --args="--app.upload-db=true"
   ```
3. 서버를 켜면 로그에 "DB에서 코스 38개를 읽었습니다"가 나옵니다. DB에 연결되지 않으면 경고를 남기고 파일로 동작합니다.

화면은 DB에 직접 접속하지 않습니다. 모든 테이블에 RLS를 켜서 Supabase 공개 API로도 읽을 수 없습니다.

#### 로그인과 관리자 (#122)

회원가입·로그인은 Supabase Auth로 합니다. 카카오와 구글 두 가지이고, 처음 로그인하면 바로 가입됩니다. 비밀번호는 받지 않습니다. 기어 드롭 신청, 내 신청 목록, 관리자 페이지만 로그인이 필요하고, 코스 추천은 로그인 없이 됩니다.

1. **Supabase 테이블**: SQL Editor에서 [db/auth.sql](db/auth.sql)을 실행합니다. 가입한 사용자마다 `profiles`에 역할(`user`)이 생깁니다.
2. **Supabase 주소 설정**: Authentication → URL Configuration
   - Site URL: 화면 주소 (예: `https://rpm-agent-j5yz.onrender.com`)
   - Redirect URLs: `https://rpm-agent-j5yz.onrender.com/**`, `http://localhost:3000/**`
3. **이메일 가입은 끕니다**: Authentication → Sign In / Providers → Email을 끕니다. Supabase 기본 메일은 인증 메일을 시간당 몇 통, 프로젝트 팀원 주소로만 보내서 일반 사용자는 가입할 수 없습니다. 이메일 가입을 쓰려면 Custom SMTP를 넣어야 합니다.
4. **카카오**: [Kakao Developers](https://developers.kakao.com/) → 내 애플리케이션. Supabase는 카카오에 이메일 동의를 항상 요청하므로, 앱을 **개인 개발자 비즈 앱**으로 전환(앱 아이콘 등록 → 카카오비즈니스 약관 동의·본인인증)하고 카카오계정(이메일)을 필수 동의로 켭니다
   - 카카오 로그인 → 활성화 ON, Redirect URI에 `https://PROJECT_ID.supabase.co/auth/v1/callback`
   - 카카오 로그인 → 보안 → Client Secret 만들고 활성화
   - 동의항목: 닉네임(필수), 프로필 사진(선택), 카카오계정(이메일, 필수)
   - Supabase Providers → Kakao에 REST API 키(Client ID)와 Client Secret을 넣고 켭니다
5. **구글**: [Google Cloud Console](https://console.cloud.google.com/) → API 및 서비스
   - OAuth 동의 화면을 만들고, 사용자 인증 정보 → OAuth 클라이언트 ID(웹 애플리케이션)
   - 승인된 리디렉션 URI에 `https://PROJECT_ID.supabase.co/auth/v1/callback`
   - Supabase Providers → Google에 클라이언트 ID와 Secret을 넣고 켭니다
6. **환경변수**: 서버에 `SUPABASE_URL`, 화면에 `VITE_SUPABASE_URL`·`VITE_SUPABASE_ANON_KEY`(Project Settings → API의 anon public 키). service_role 키는 어디에도 넣지 않습니다.
7. **관리자 지정**: 관리자로 쓸 계정으로 한 번 로그인한 뒤 SQL Editor에서 실행합니다. 그 계정으로 로그인하면 첫 화면이 채팅 대신 기어 드롭 신청 내역으로 바뀝니다 (`/admin`도 같음).
   ```sql
   update public.profiles set role = 'admin' where email = '관리자@이메일';
   ```

구글 앱을 "프로덕션"으로 게시하려면 브랜딩에 홈페이지(`https://rpm-agent-j5yz.onrender.com`)와 개인정보처리방침(`/privacy`) 주소가 필요합니다. 게시 전에는 테스트 사용자로 등록한 계정만 구글로 로그인할 수 있습니다.

카카오·구글 로그인은 작은 창에서 진행해 보던 추천 결과가 그대로 남습니다. 브라우저가 팝업을 막으면 페이지 전체가 로그인 화면으로 넘어갔다 돌아옵니다.

#### 내 신청 (`/my-gear-drop`)

로그인한 러너가 자기 계정으로 낸 신청과 상태를 최근 것부터 봅니다. 신청번호(8자리)는 RPM에 취소·변경을 말할 때 씁니다.

#### 신청 내역 삭제 (시연 후)

기어 드롭 신청에는 이름과 연락처가 들어 있어 시연이 끝나면 지웁니다. 관리자 페이지에서 "전체"를 고르고 "보이는 N건 삭제"를 누릅니다. 되돌릴 수 없습니다.

DB 설정이 없으면 신청은 화면에만 완료로 나오고 저장되지 않습니다 (로컬 개발용).

선택 값은 `.env`에 빈 값으로 적으면 기본값 대신 빈 값이 들어가므로, 쓰지 않을 때는 줄을 지우거나 주석으로 둡니다.

### 화면 (`frontend/.env.local` 또는 배포 환경변수, 예시: [frontend/.env.example](frontend/.env.example))

| 이름 | 용도 | 발급처 |
| --- | --- | --- |
| `VITE_API_BASE` | 서버 API 주소. 개발 중에는 비움(`/api` → Vite 프록시), 배포 때 `https://서버도메인/api` | — |
| `VITE_CHAT_API_BASE` | 추천 스트림과 기어 드롭 신청·내 신청 목록을 보낼 서버 주소. 비우면 `VITE_API_BASE`. Render에서는 백엔드 주소 + `/api` ([docs/배포.md](docs/배포.md)) | — |
| `VITE_SUPABASE_URL`, `VITE_SUPABASE_ANON_KEY` | 카카오·구글 로그인 (공개되는 값). service_role 키는 넣지 않음 | Supabase → Project Settings → API의 Project URL과 anon public 키 |
| `VITE_KAKAO_JS_KEY` | 카카오맵 지도 표시 (공개되는 키) | Kakao Developers → 같은 앱의 앱 → 플랫폼 키 → JavaScript 키. 그 키의 JavaScript SDK 도메인에 `http://localhost:3000`과 배포 도메인을 등록해 다른 사이트에서 못 쓰게 제한 |

카카오 REST 키와 JavaScript 키는 같은 앱에서 나오지만, REST 키는 서버에만 둡니다.

## 배포

`main`에 push하면 GitHub Actions가 백엔드·화면 Docker 이미지를 GHCR에 올리고, 설정된 곳(Render 또는 서버 한 대)에 배포합니다.
PR에서는 배포하지 않고 검사만 합니다.

- `develop`으로 가는 PR: 바뀐 영역만 검사 (백엔드 테스트, 코스 데이터 검사, 화면 빌드 — `backend_ci.yml`)
- `main`으로 가는 PR: 세 영역 모두 검사
- 배포에 들어가는 파일이 바뀐 PR: Docker 이미지가 빌드되는지도 확인 (`deploy.yml`)

`data/courses.json`을 고쳤으면 배포 뒤에도 DB에 다시 올리고 서버를 다시 시작해야 반영됩니다 (위 "DB 연결"). 자세한 설정은 [docs/배포.md](docs/배포.md)를 봅니다.

## 평가

기획서의 엣지 케이스를 문장으로 옮긴 평가 세트가 [eval/](eval/README.md)에 있습니다. 실제 AI 모델을 부르므로 CI에서는 돌리지 않습니다.

```powershell
python eval/run_eval.py
```

## 문서

| 문서 | 내용 |
| --- | --- |
| [기획서](docs/기획서.md) · [콘셉트](docs/콘셉트.md) · [스토리](docs/스토리.md) | 서비스 기획 |
| [페르소나](docs/페르소나.md) · [설문 리포트](docs/report.html) | 사용자 (설문은 AI가 만든 가상 응답) |
| [기능목록](docs/기능목록.md) · [화면목록](docs/화면목록.md) | 기능 우선순위, 화면 구성 |
| [발표 슬라이드](docs/발표/slides.html) | 2분 30초 발표 자료 (시연 영상·스크린샷 포함) |
| [배포](docs/배포.md) | Render·서버 배포 방법 |
| [개선기록](docs/개선기록.md) | 문제 → 원인 → 고친 내용 → 확인 |

## 현재 상태

- [x] 화면: 홈, 채팅·카드·지도·상세, 기어 드롭 신청·내 신청 목록, 관리자 페이지, 즐겨찾기·공유
- [x] 에이전트 루프(Claude·Gemini), 도구 9개, 안전장치(호출 제한·중복 호출·특보 중단·코스 ID 검증·금지 표현)
- [x] 공공데이터 CSV/GPX → courses.json 변환, AI 소개글 검수
- [x] 올레·둘레길 경로를 현재 경로에 맞게 보정 (둘레길 새 GPX, 올레는 카카오맵 표시 기준)
- [x] 기상청 단기예보·특보, 천문연구원 출몰시각, 카카오 로컬 API 연동
- [x] Supabase(PostGIS) 연결, 기어 드롭 신청 DB 저장
- [x] 카카오·구글 로그인, 관리자 역할
- [x] Docker 배포(Render, 서버 한 대), 반복 요청 제한
- [ ] RPM 담당자 알림 채널 (RPM과 합의 후)

RPM 서비스(러닝 스테이션, 기어 드롭)는 준비 중이라 모든 RPM 데이터는 **예시 데이터**입니다.
