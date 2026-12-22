// 화면 흐름: 채팅 입력 → 추천 결과(카드·지도) → 코스 상세 → 기어 드롭 신청
import { useEffect, useMemo, useState } from "react";
import Admin from "./Admin.jsx";
import * as Api from "./api.js";
import AccountButton from "./components/AccountButton.jsx";
import AuthDialog from "./components/AuthDialog.jsx";
import ChatPanel from "./components/ChatPanel.jsx";
import CourseCards from "./components/CourseCards.jsx";
import DetailDialog from "./components/DetailDialog.jsx";
import GearDropDialog from "./components/GearDropDialog.jsx";
import Home from "./components/Home.jsx";
import KakaoMap from "./components/KakaoMap.jsx";
import RunSummary from "./components/RunSummary.jsx";
import StationDialog from "./components/StationDialog.jsx";
import WeatherBar from "./components/WeatherBar.jsx";
import { supabase, useAuth } from "./lib/auth.js";
import { carRoutesOf } from "./lib/cautions.js";
import { REGIONS } from "./lib/examples.js";
import { DEFAULT_PACE, loadPace, savePace } from "./lib/pace.js";
import { addStep } from "./lib/progress.js";
import { nearStation, planOf } from "./lib/route.js";
import { linkQuery, loadFavorites, saveFavorites } from "./lib/saved.js";

const GREETING = { role: "assistant", text: "어디서, 얼마나, 어떤 풍경을 보며 달리고 싶으세요?" };

export default function App() {
  const [history, setHistory] = useState([]); // 서버로 보내는 [{ role, content }]
  const [messages, setMessages] = useState([GREETING]); // 화면에 보이는 말풍선
  const [courses, setCourses] = useState({}); // id → course
  const [rpm, setRpm] = useState(null);
  const [result, setResult] = useState(null); // 마지막 AgentResult
  const [ask, setAsk] = useState(null); // 서버가 되묻는 것: "REGION" | "COURSE" | null (#29)
  const [busy, setBusy] = useState(false);
  const [failed, setFailed] = useState(false); // 마지막 요청이 실패해 "다시 시도" 버튼을 보여 줌 (#31)
  const [steps, setSteps] = useState([]); // 답을 기다리는 동안의 진행 문구 (#24)
  const [selected, setSelected] = useState(null); // 누른 카드의 pick
  const [dialog, setDialog] = useState(null); // "detail" | "geardrop" | "station" | null
  const [mapStation, setMapStation] = useState(null); // 지도에서 누른 스테이션
  const [running, setRunning] = useState(false); // "이 코스로 달리기"를 눌러 selected만 보는 중 (#37)
  const [focusRoute, setFocusRoute] = useState(null);
  const [pace, setPace] = useState(loadPace); // 분/km (#38). 지난번 고른 값, 없으면 7
  const [favorites, setFavorites] = useState(loadFavorites); // [{ query, name }] (#32)
  const [openError, setOpenError] = useState(""); // 링크·즐겨찾기를 열지 못했을 때 첫 화면에 보임
  const auth = useAuth();
  const [login, setLogin] = useState(null); // 로그인 창: { reason, then: 로그인 뒤 열 창 } | null (#122)
  const [admin, setAdmin] = useState(false); // 관리자로 로그인하면 채팅 대신 기어 드롭 신청 내역만 보여 줌

  useEffect(() => {
    setAdmin(false);
    if (auth.user) Api.fetchMe().then((me) => setAdmin(me.admin), () => {});
  }, [auth.user?.id]); // eslint-disable-line react-hooks/exhaustive-deps

  // 기어 드롭은 로그인해야 신청할 수 있음. 로그인 창에서 로그인하면 바로 신청 창을 엶
  function openGearDrop() {
    if (supabase && !auth.user) setLogin({ reason: "기어 드롭을 신청하려면 로그인해 주세요.", then: "geardrop" });
    else setDialog("geardrop");
  }

  // 카카오·구글 로그인이 실패해 돌아오면 로그인 창에 안내
  useEffect(() => {
    if (auth.failed) setLogin({ reason: "로그인하지 못했어요. 다시 시도해 주세요." });
  }, []); // eslint-disable-line react-hooks/exhaustive-deps

  useEffect(() => {
    if (!auth.user || !login) return;
    if (login.then) setDialog(login.then);
    setLogin(null);
  }, [auth.user]); // eslint-disable-line react-hooks/exhaustive-deps

  function changePace(value) {
    setPace(value);
    savePace(value);
  }

  async function loadData() {
    const [courseList, rpmData] = await Promise.all([Api.fetchCourses(), Api.fetchRpm()]);
    const byId = Object.fromEntries(courseList.map((c) => [c.id, c]));
    setCourses(byId);
    setRpm(rpmData);
    return byId;
  }

  /** 공유 링크나 즐겨찾기를 추천 카드 한 장으로 보여 줌 (#32). query는 linkQuery가 만든 것 */
  async function openLink(query, reason) {
    const params = new URLSearchParams(query);
    const courseId = params.get("course");
    setOpenError("");
    try {
      const byId = rpm ? courses : await loadData();
      if (!byId[courseId]) throw new Error(`없는 코스: ${courseId}`);
      const segments = params.has("from") ? { [courseId]: await Api.fetchSegment(courseId, params) } : {};
      const opened = { status: "OK", recommendations: [{ courseId, reason }], toolOutputs: { cut_route: { segments } } };
      setResult((prev) => prev ?? opened); // 그사이 추천을 받았으면 그대로 둠
    } catch (e) {
      console.warn(e);
      setOpenError("코스를 열지 못했어요. 링크를 확인하거나 잠시 후 다시 시도해 주세요.");
    }
  }

  useEffect(() => {
    if (new URLSearchParams(location.search).has("course")) openLink(location.search, "공유받은 코스예요.");
    else loadData().catch((e) => console.warn("서버에 연결하지 못했어요", e));
  }, []); // eslint-disable-line react-hooks/exhaustive-deps

  function toggleFavorite(pick) {
    const query = linkQuery(pick);
    const { km, shape } = planOf(pick, pace);
    const next = favorites.some((f) => f.query === query)
      ? favorites.filter((f) => f.query !== query)
      : [...favorites, { query, name: `${pick.course.name} ${km}km ${shape}` }];
    setFavorites(next);
    saveFavorites(next);
  }

  const stations = useMemo(() => rpm?.stations || [], [rpm]);

  // 추천 카드와 지도에 같이 쓰는 값: 코스, 자른 구간, 그릴 경로
  const picks = useMemo(() => {
    if (!result || result.status === "WEATHER_WARNING") return [];
    // 이번에 자르지 않은 코스는 직전 턴 구간을 이어 씀 ("2번으로 할래"에서 AI가 다시 자르지 않은 경우, #20)
    const segments = { ...result.prevSegments, ...(result.toolOutputs?.cut_route?.segments || {}) };
    return (result.recommendations || [])
      .map((rec) => {
        const course = courses[rec.courseId];
        if (!course) return null;
        const segment = segments[rec.courseId];
        const route = segment?.route || course.route;
        return { rec, course, segment, route, near: nearStation(route, stations) };
      })
      .filter(Boolean);
  }, [result, courses, stations]);

  const routes = useMemo(() => (running ? [selected.route] : picks.map((p) => p.route)), [picks, running, selected]);
  const carRoutes = useMemo(() => (running ? [selected] : picks).flatMap(carRoutesOf), [picks, running, selected]);

  // 새 추천이 나오면 추천 경로가 모두 보이게 맞춤 (#27). 카드를 누르면 그 코스로 (openDetail)
  useEffect(() => {
    setFocusRoute(picks.length ? picks.flatMap((p) => p.route || []) : null);
  }, [picks]);

  const addMessage = (role, text, assumptions = []) =>
    setMessages((prev) => [...prev, { role, text, assumptions }]);

  function send(text) {
    if (!text.trim() || busy) return;
    addMessage("user", text);
    const nextHistory = [...history, { role: "user", content: text }];
    setHistory(nextHistory);
    request(nextHistory);
  }

  /** 실패한 요청을 그대로 다시 보냄. history는 답을 못 받은 사용자 말로 끝나 있음 */
  function retry() {
    setMessages((prev) => prev.slice(0, -1)); // 에러 말풍선
    request(history);
  }

  function fail(text) {
    addMessage("assistant", text);
    setFailed(true);
  }

  async function request(nextHistory) {
    setBusy(true);
    setFailed(false);
    setAsk(null);
    setRunning(false);
    setSteps([]);
    try {
      if (!rpm) await loadData(); // 처음에 서버에 연결하지 못했으면 카드를 그릴 코스 데이터부터
      const res = await Api.chatStream(nextHistory, (tool) => setSteps((s) => addStep(s, tool)));
      // AI 호출 실패: 직전 카드는 그대로 두고 다시 시도하게 함
      if (res.status === "ERROR") {
        fail(res.reply);
        return;
      }
      setResult((prev) => {
        const prevSegments = { ...prev?.prevSegments, ...(prev?.toolOutputs?.cut_route?.segments || {}) };
        // 되묻기만 하고 새 추천이 없으면 직전 카드를 그대로 둠 ("1번, 2번 중 어느 코스인가요?"에 답할 수 있게)
        if (prev && res.status === "NEED_CLARIFICATION" && !res.recommendations?.length) {
          return { ...prev, reply: res.reply, context: res.context ?? prev.context };
        }
        return { ...res, prevSegments };
      });
      // 채팅에서 걷기나 "5km 30분"처럼 말해 서버가 기본값과 다른 페이스로 계산했으면 그 값을 고름 (#38)
      const serverPace = Object.values(res.toolOutputs?.cut_route?.segments || {})[0]?.paceMinPerKm;
      if (serverPace && serverPace !== DEFAULT_PACE) changePace(serverPace);
      addMessage("assistant", res.reply, res.assumptions);
      setAsk(res.ask);
      // 서버가 만든 직전 추천·조건 요약(#20)을 붙여 보내야 다음 턴에 "조금 더 짧게", "2번"을 알아들음
      const content = res.context ? `${res.reply}\n\n${res.context}` : res.reply;
      setHistory((prev) => [...prev, { role: "assistant", content }]); // 기다리는 동안 기어 드롭 신청 기록이 끼었을 수 있음
    } catch (e) {
      fail(navigator.onLine ? "잠시 문제가 생겼어요. 다시 시도해 주세요." : "인터넷 연결이 끊겼어요. 연결을 확인하고 다시 시도해 주세요.");
      console.error(e);
    } finally {
      setBusy(false);
    }
  }

  // 되묻기에 바로 답하는 버튼 (#29). 번호는 카드·지도 번호와 같음
  const answers =
    ask === "REGION"
      ? REGIONS.map((r) => ({ label: r, text: `${r} 근처요` }))
      : ask === "COURSE"
        ? picks.map((p, i) => ({ label: `${i + 1}번 ${p.course.name}`, text: `${i + 1}번(${p.course.name})으로 할래요` }))
        : [];

  function openDetail(pick) {
    setSelected(pick);
    setFocusRoute(pick.route);
    setDialog("detail");
  }

  function startRun() {
    setRunning(true);
    setDialog(null);
  }

  function backToCards() {
    setRunning(false);
    setFocusRoute(picks.flatMap((p) => p.route || []));
  }

  async function handleGearDropSubmit(payload) {
    const saved = await Api.submitGearDrop({ ...payload, courseId: selected.course.id });
    const text = `기어 드롭 신청 요청을 보냈어요. RPM이 확인하면 확정됩니다. 취소·변경 문의: ${saved.contact}`;
    addMessage("assistant", `신청번호: ${saved.number}. ${text}`);
    // AI도 신청한 것을 알아야 "취소할게요"에 문의처를 안내함. 답을 못 받은 사용자 말이 끝에 있으면 그 앞에 (다시 시도용)
    setHistory((prev) => {
      const at = prev.at(-1)?.role === "user" ? prev.length - 1 : prev.length;
      return [...prev.slice(0, at), { role: "assistant", content: text }, ...prev.slice(at)];
    });
    return saved;
  }

  /** 기어 드롭 "취소": 아직 보낸 것이 없으므로 초안만 버리고 보던 코스 안내로 돌아감 */
  function discardGearDrop() {
    setResult((prev) => {
      const { suggest_gear, draft_gear_drop, ...toolOutputs } = prev.toolOutputs || {};
      return { ...prev, toolOutputs };
    });
    setDialog(running ? null : "detail");
  }

  /** 장비 추천·초안은 그 코스로 만든 것만 씀 (다른 카드를 고르면 장소가 맞지 않음) */
  const forSelected = (output) => (output?.courseId === selected?.course.id ? output : null);

  // 아직 아무것도 묻지 않았고 링크·즐겨찾기로 연 코스도 없으면 첫 화면
  const account = <AccountButton user={auth.user} onLogin={() => setLogin({})} />;
  const authDialogs = login && <AuthDialog reason={login.reason} onClose={() => setLogin(null)} />;

  if (admin) return <Admin />;

  if (history.length === 0 && !result) {
    return (
      <>
        <Home onSend={send} favorites={favorites} onOpen={(f) => openLink(f.query, "즐겨찾기한 코스예요.")} error={openError} account={account} loggedIn={Boolean(auth.user)} />
        {authDialogs}
      </>
    );
  }

  return (
    <>
      <header className="px-6 py-2 max-[800px]:px-4 max-[800px]:py-2 border-b border-border bg-card flex items-center gap-3">
        <h1 className="m-0 flex items-center shrink-0">
          <img
            src="/logo-jeju.png"
            alt="뛰멍쉬멍"
            className="h-9 sm:h-10 w-auto object-contain select-none"
          />
        </h1>
        <p className="m-0 text-xs sm:text-sm text-muted-foreground max-[800px]:hidden">
          오늘의 나에게 맞는 올레길·숲길 러닝 코스를 AI 에이전트가 찾아 줍니다.
        </p>
        <div className="ml-auto">{account}</div>
      </header>

      {/* 데스크톱: 지도 서비스처럼 왼쪽 지도, 오른쪽 채팅. 모바일: 위 지도, 아래 채팅 */}
      <main className="flex flex-row h-[calc(100vh-57px)] max-[800px]:flex-col max-[800px]:h-auto">
        <section className="relative flex-1 min-w-0 border-r border-border max-[800px]:flex-none max-[800px]:border-r-0 max-[800px]:border-b max-[800px]:sticky max-[800px]:top-0 max-[800px]:z-20 max-[800px]:h-[34vh] max-[800px]:min-h-[200px]">
          <KakaoMap routes={routes} carRoutes={carRoutes} stations={stations} onStation={setMapStation} focusRoute={focusRoute} />
        </section>

        <div className="flex flex-col w-[440px] shrink-0 min-h-0 max-[800px]:w-full">
        <ChatPanel
          messages={messages}
          showExamples={history.length === 0}
          answers={answers}
          busy={busy}
          steps={steps}
          onRetry={failed ? retry : null}
          onSend={send}
          header={<WeatherBar weather={result?.toolOutputs?.get_weather} sun={result?.toolOutputs?.get_sun_times} />}
        >
          {running ? (
            <RunSummary
              pick={selected}
              pace={pace}
              sunset={result?.toolOutputs?.get_sun_times?.sunset}
              onStation={() => setDialog("station")}
              onGearDrop={openGearDrop}
              onBack={backToCards}
            />
          ) : (
            <CourseCards
              warning={result?.status === "WEATHER_WARNING"}
              warningType={result?.toolOutputs?.get_weather?.warningType}
              picks={picks}
              pace={pace}
              sunset={result?.toolOutputs?.get_sun_times?.sunset}
              onSelect={openDetail}
            />
          )}
        </ChatPanel>
        </div>

      </main>

      <DetailDialog
        open={dialog === "detail"}
        selected={selected}
        favorite={Boolean(selected) && favorites.some((f) => f.query === linkQuery(selected))}
        onFavorite={() => toggleFavorite(selected)}
        onRun={startRun}
        onStation={() => setDialog("station")}
        onGearDrop={openGearDrop}
        onClose={() => setDialog(null)}
      />

      {dialog === "station" && <StationDialog station={selected.near.station} onClose={() => setDialog(null)} />}

      {mapStation && <StationDialog station={mapStation} onClose={() => setMapStation(null)} />}

      {dialog === "geardrop" && (
        <GearDropDialog
          pick={selected}
          pace={pace}
          catalog={rpm?.gearCatalog || []}
          gear={forSelected(result?.toolOutputs?.suggest_gear)}
          draft={forSelected(result?.toolOutputs?.draft_gear_drop)}
          onSubmit={handleGearDropSubmit}
          onDiscard={discardGearDrop}
          onClose={() => setDialog(null)}
        />
      )}

      {authDialogs}
    </>
  );
}
