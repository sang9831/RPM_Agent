# CLAUDE.md

## 프로젝트 소개

**뛰멍쉬멍** — 원하는 거리·풍경·시간대를 한 문장으로 말하면 AI 에이전트가 날씨와 코스 데이터를 조회해 제주 올레길·한라산둘레길 38개 코스에서 러닝 코스를 추천하고, 러너패스 RPM의 스테이션 안내와 기어 드롭 신청까지 이어 주는 웹 서비스. 러너패스 RPM 기업과제이고 혼자 개발한다.

- 화면: `frontend/` (React, Vite, Tailwind, 카카오맵)
- 서버: `backend/` (Java 25, Spring Boot). 에이전트 루프는 `agent/service/AgentService.java`, 도구 9개는 `agent/tools/`, 프롬프트는 `src/main/resources/prompts/system-prompt.md`
- 데이터: `data/courses.json`은 `data/scripts/build_courses.py`로 만든다. 직접 고치지 않는다
- 배포: Render(화면·서버), Supabase(DB·로그인). https://rpm-agent-j5yz.onrender.com

### 무엇을 참고하면 좋은지

| 알고 싶은 것 | 파일 |
| --- | --- |
| 최근에 한 일, 남은 일 | [개발일지.md](개발일지.md) (맨 아래가 최근) |
| 기능, 폴더 구조, 실행 방법, 환경변수 | [README.md](README.md) |
| 문제의 원인과 고친 과정 | [docs/개선기록.md](docs/개선기록.md) |
| 서비스 규칙, 엣지 케이스 | [docs/기획서.md](docs/기획서.md) |
| 화면 구성, 기능 우선순위 | [docs/화면목록.md](docs/화면목록.md), [docs/기능목록.md](docs/기능목록.md) |
| 배포 설정 | [docs/배포.md](docs/배포.md) |
| 실제 AI로 답변 평가 | [eval/README.md](eval/README.md) |
| 새 대화를 시작할 때 붙여 넣는 프롬프트 | [continue.md](continue.md) |

### 확인 명령

```powershell
cd backend; .\gradlew.bat test            # 백엔드 테스트 (API 키 없이 실행됨)
cd frontend; npm run build                # 화면 빌드 (화면 테스트는 없음)
python data/scripts/check_courses.py data/courses.json --tags data/course_tags.csv   # 코스 데이터 검사
```

### 이 프로젝트에서 지킬 것

- 사용자에게 하는 답변은 모두 한국어로 쓴다.
- `develop`에서 작업 브랜치를 만들고 PR은 `develop`으로 보낸다. `main`에는 `develop` → `main` 릴리스 PR로만 합친다. `main`에 합치면 자동으로 배포된다.
- 저장소가 공개라서 키, 비밀번호, 개인정보를 커밋하지 않는다. `VITE_`로 시작하는 값은 화면에 공개된다.
- 배포 서버는 `courses.json`이 아니라 DB를 읽는다. `data/courses.json`이나 `data/rpm.sample.json`을 고치면 사용자 확인을 받고 DB에 올린 뒤 서버를 다시 시작한다 (README "DB 연결").
- RPM 데이터(스테이션, 장비)는 모두 예시이고, 설문은 AI가 만든 가상 응답이다. 실제 자료처럼 쓰지 않는다.
- AI로 만든 이미지는 쓰기 전에 사용자에게 보여 주고 확인받는다.

---

## 작업 원칙

Behavioral guidelines to reduce common LLM coding mistakes. Merge with project-specific instructions as needed.

**Tradeoff:** These guidelines bias toward caution over speed. For trivial tasks, use judgment.

## 1. Think Before Coding

**Don't assume. Don't hide confusion. Surface tradeoffs.**

Before implementing:
- State your assumptions explicitly. If uncertain, ask.
- If multiple interpretations exist, present them - don't pick silently.
- If a simpler approach exists, say so. Push back when warranted.
- If something is unclear, stop. Name what's confusing. Ask.

## 2. Simplicity First

**Minimum code that solves the problem. Nothing speculative.**

- No features beyond what was asked.
- No abstractions for single-use code.
- No "flexibility" or "configurability" that wasn't requested.
- No error handling for impossible scenarios.
- If you write 200 lines and it could be 50, rewrite it.

Ask yourself: "Would a senior engineer say this is overcomplicated?" If yes, simplify.

## 3. Surgical Changes

**Touch only what you must. Clean up only your own mess.**

When editing existing code:
- Don't "improve" adjacent code, comments, or formatting.
- Don't refactor things that aren't broken.
- Match existing style, even if you'd do it differently.
- If you notice unrelated dead code, mention it - don't delete it.

When your changes create orphans:
- Remove imports/variables/functions that YOUR changes made unused.
- Don't remove pre-existing dead code unless asked.

The test: Every changed line should trace directly to the user's request.

## 4. Goal-Driven Execution

**Define success criteria. Loop until verified.**

Transform tasks into verifiable goals:
- "Add validation" → "Write tests for invalid inputs, then make them pass"
- "Fix the bug" → "Write a test that reproduces it, then make it pass"
- "Refactor X" → "Ensure tests pass before and after"

For multi-step tasks, state a brief plan:
```
1. [Step] → verify: [check]
2. [Step] → verify: [check]
3. [Step] → verify: [check]
```

Strong success criteria let you loop independently. Weak criteria ("make it work") require constant clarification.

---

**These guidelines are working if:** fewer unnecessary changes in diffs, fewer rewrites due to overcomplication, and clarifying questions come before implementation rather than after mistakes.

---

## 개발일지 작성 규칙

**작업이 끝날 때마다 [개발일지.md](개발일지.md)에 이어서 기록한다.** 사용자가 따로 말하지 않아도 한다.

- 파일 맨 아래에 이어 쓴다. 오늘 날짜 제목(`## YYYY-MM-DD · 한 줄 요약`)이 있으면 그 안에 더하고, 없으면 새로 만든다.
- 항목은 `한 일`, `정한 것`, `남은 일`. 쓸 내용이 없는 항목은 뺀다.
- 한 일은 한두 줄로 요약하고, 있으면 PR·이슈 번호를 적는다. 확인하지 못한 것은 확인하지 못했다고 적는다.
- 지난 날짜의 기록은 틀린 내용을 바로잡을 때만 고친다.
- 문제를 고쳤으면 [docs/개선기록.md](docs/개선기록.md)에도 문제 → 원인 → 고친 방법 → 확인 순서로 자세히 적는다.
- 코드와 같은 커밋이나 PR에 함께 넣는다.
- 버전, 남은 일처럼 [continue.md](continue.md)에 적힌 내용이 달라졌으면 그 파일도 고친다.
- 질문에 답하거나 파일을 읽기만 한 작업은 적지 않는다.
