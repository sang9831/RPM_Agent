// 화면 흐름: 채팅 입력 → 추천 결과(카드·지도) → 코스 상세 → 기어 드롭 신청
const state = {
  history: [],          // [{ role, content }]
  courses: {},          // id → course
  rpm: null,
  result: null,         // 마지막 AgentResult
  selectedId: null,
};

const $ = (sel) => document.querySelector(sel);

function escapeHtml(text) {
  const div = document.createElement("div");
  div.textContent = text ?? "";
  return div.innerHTML;
}

function addMessage(role, text, assumptions = []) {
  const el = document.createElement("div");
  el.className = `msg ${role}`;
  el.innerHTML = escapeHtml(text) + assumptions.map((a) => `<span class="assumption">${escapeHtml(a)}</span>`).join("");
  $("#messages").appendChild(el);
  el.scrollIntoView({ behavior: "smooth" });
}

function setProgress(text) {
  $("#progress").textContent = text || "";
  $("#progress").classList.toggle("hidden", !text);
}

async function send(text) {
  if (!text.trim()) return;
  addMessage("user", text);
  state.history.push({ role: "user", content: text });
  $("#examples").classList.add("hidden");
  setProgress("날씨 확인 중 · 코스 찾는 중…"); // TODO: 서버 SSE로 실제 도구 진행 상황 표시

  try {
    const result = await Api.chat(state.history);
    state.result = result;
    addMessage("assistant", result.reply, result.assumptions);
    state.history.push({ role: "assistant", content: result.reply });
    renderWeather(result.toolOutputs?.get_weather, result.toolOutputs?.get_sun_times);
    renderCards(result);
  } catch (e) {
    addMessage("assistant", "잠시 문제가 생겼어요. 다시 시도해 주세요.");
    console.error(e);
  } finally {
    setProgress("");
  }
}

function renderWeather(weather, sun) {
  const el = $("#weather");
  if (!weather) return el.classList.add("hidden");
  el.classList.remove("hidden");
  el.textContent = weather.forecastAvailable === false
    ? "아직 예보가 없어요"
    : `${weather.sky} · ${weather.tempC}℃ · 바람 ${weather.windMs}m/s · 강수 ${weather.rainProb}%` +
      (sun ? ` · 일출 ${sun.sunrise} · 일몰 ${sun.sunset}` : "");
}

function cautionsOf(course, segment) {
  const list = [];
  if (course.tags?.carTraffic) list.push("차량 통행 구간 있음");
  if (course.tags?.lateAfternoonCaution) list.push("늦은 오후 진입 자제");
  if (course.tags?.surface && course.tags.surface !== "PAVED") list.push("비가 오면 미끄러울 수 있어요");
  if (course.id === "olle-7") list.push("경로 변경 구간 있음");
  // TODO: 일몰 시각 - 예상 시간으로 "HH:MM 전 출발" 계산
  return list;
}

function renderCards(result) {
  const box = $("#cards");
  box.innerHTML = "";
  MapView.clear();

  if (result.status === "WEATHER_WARNING") {
    box.innerHTML = `<div class="card">오늘은 러닝을 쉬어 가는 걸 권해요.</div>`;
    return;
  }

  const segments = result.toolOutputs?.cut_route?.segments || {};
  result.recommendations.forEach((rec, i) => {
    const course = state.courses[rec.courseId];
    if (!course) return;
    const seg = segments[rec.courseId];
    const route = seg?.route || course.route;
    const km = seg?.distanceKm ?? course.lengthKm;
    const minutes = seg?.estMinutes;

    const card = document.createElement("div");
    card.className = `card ${course.type === "FOREST" ? "forest" : ""}`;
    card.innerHTML = `
      <h3>${escapeHtml(course.name)}</h3>
      <div class="meta">${km}km${seg?.roundTrip ? " 왕복" : ""}${minutes ? ` · 러닝 약 ${minutes}분` : ""} · 오르막 ${course.tags?.climb ?? "-"}</div>
      <p class="reason">${escapeHtml(rec.reason)}</p>
      <div class="caution">${cautionsOf(course, seg).map(escapeHtml).join(" · ")}</div>`;
    card.addEventListener("click", () => openDetail(course, seg));
    box.appendChild(card);
    MapView.drawRoute(route, i);
  });

  const first = result.recommendations[0];
  if (first) MapView.focus(segments[first.courseId]?.route || state.courses[first.courseId]?.route);
}

function openDetail(course, seg) {
  state.selectedId = course.id;
  MapView.focus(seg?.route || course.route);
  $("#detail-body").innerHTML = `
    <h2>${escapeHtml(course.name)}</h2>
    <p>${escapeHtml(course.waypoints?.join(" → "))}</p>
    <p><!-- TODO: AI가 미리 생성한 소개글 · 경관 포인트 --></p>
    <div class="caution"><strong>주의할 점</strong> ${cautionsOf(course, seg).map(escapeHtml).join(" · ") || "없음"}</div>`;
  const near = state.result?.toolOutputs?.find_station?.near;
  $("#btn-station").classList.toggle("hidden", !near);
  $("#detail-dialog").showModal();
}

function openGearDrop() {
  const form = $("#geardrop-form");
  const draft = state.result?.toolOutputs?.draft_gear_drop;
  const suggested = state.result?.toolOutputs?.suggest_gear?.items || [];
  const suggestedIds = new Set(suggested.map((s) => s.gearId));

  $("#gear-items").innerHTML = (state.rpm?.gearCatalog || [])
    .map((g) => {
      const reason = suggested.find((s) => s.gearId === g.id)?.reason;
      return `<label class="gear-row">
        <input type="checkbox" name="gear" value="${g.id}" ${suggestedIds.has(g.id) ? "checked" : ""} />
        <span>${escapeHtml(g.name)}</span>
        ${g.sizes ? `<input name="size-${g.id}" placeholder="사이즈" />` : "<span></span>"}
        ${reason ? `<small>${escapeHtml(reason)}</small>` : ""}
      </label>`;
    })
    .join("");

  const course = state.courses[state.selectedId];
  form.deliveryPlace.value = draft?.deliveryPlace || course?.start?.name || "";
  form.pickupPlace.value = draft?.pickupPlace || course?.end?.name || "";
  form.deliveryAt.value = draft?.deliveryAt?.slice(0, 16) || "";
  form.pickupAt.value = draft?.pickupAt?.slice(0, 16) || "";

  $("#detail-dialog").close();
  $("#geardrop-dialog").showModal();
}

async function submitGearDrop(event) {
  event.preventDefault();
  const form = event.target;
  const items = [...form.querySelectorAll('input[name="gear"]:checked')].map((el) => ({
    gearId: el.value,
    size: form.querySelector(`[name="size-${el.value}"]`)?.value || null,
  }));
  const payload = {
    courseId: state.selectedId,
    items,
    deliveryPlace: form.deliveryPlace.value,
    deliveryAt: form.deliveryAt.value,
    pickupPlace: form.pickupPlace.value,
    pickupAt: form.pickupAt.value,
    name: form.applicantName.value,
    phone: form.phone.value,
    consent: form.consent.checked,
  };
  try {
    const saved = await Api.submitGearDrop(payload);
    $("#geardrop-dialog").close();
    addMessage("assistant",
      `기어 드롭 신청 요청을 보냈어요. RPM이 확인하면 확정됩니다. 취소·변경은 ${saved.contact}로 문의해 주세요.`);
  } catch (e) {
    alert("신청을 보내지 못했어요. 입력값을 확인해 주세요.");
  }
}

async function init() {
  await MapView.init();
  try {
    const [courses, rpm] = await Promise.all([Api.courses(), Api.rpm()]);
    courses.forEach((c) => (state.courses[c.id] = c));
    state.rpm = rpm;
    MapView.drawStations(rpm.stations);
  } catch (e) {
    console.warn("서버에 연결하지 못했어요", e);
  }

  $("#chat-form").addEventListener("submit", (e) => {
    e.preventDefault();
    const input = $("#chat-input");
    send(input.value);
    input.value = "";
  });
  document.querySelectorAll("#examples button").forEach((b) => b.addEventListener("click", () => send(b.textContent)));
  document.querySelectorAll("[data-close]").forEach((b) => b.addEventListener("click", () => b.closest("dialog").close()));
  $("#btn-geardrop").addEventListener("click", openGearDrop);
  $("#btn-share").addEventListener("click", () => {
    navigator.clipboard?.writeText(`${location.origin}${location.pathname}?course=${state.selectedId}`);
  });
  $("#geardrop-form").addEventListener("submit", submitGearDrop);
}

init();
