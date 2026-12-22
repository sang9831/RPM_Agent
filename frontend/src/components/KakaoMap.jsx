// 카카오맵: 추천 경로, 출발·도착점, 러닝 스테이션 표시
import { useEffect, useRef, useState } from "react";
import { JEJU_CENTER, KAKAO_JS_KEY } from "../config.js";

const COLORS = ["#147D8C", "#EA6A0B", "#52942B"];
const CAR_COLOR = "#374151"; // 차도. 코스 색 세 가지와 모두 구분되는 짙은 회색

let sdkPromise = null;
export function loadKakaoSdk() {
  if (!sdkPromise) {
    sdkPromise = new Promise((resolve, reject) => {
      const script = document.createElement("script");
      script.src = `https://dapi.kakao.com/v2/maps/sdk.js?appkey=${KAKAO_JS_KEY}&autoload=false&libraries=services`;
      script.onload = () => window.kakao.maps.load(() => resolve(window.kakao));
      script.onerror = () => {
        sdkPromise = null;
        reject(new Error("카카오맵 SDK를 불러오지 못했어요"));
      };
      document.head.appendChild(script);
    });
  }
  return sdkPromise;
}

const toLatLng = (kakao, [lat, lng]) => new kakao.maps.LatLng(lat, lng);

// 마커 아이콘 (SVG, 글자색을 따라감)
const FLAG_ICON =
  '<svg viewBox="0 0 16 16" width="12" height="12" aria-hidden="true"><path d="M3 15V1.5M3 2h9l-2 3 2 3H3" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"/></svg>';
const PLAY_ICON =
  '<svg viewBox="0 0 16 16" width="11" height="11" aria-hidden="true"><path d="M5 3l8 5-8 5z" fill="currentColor"/></svg>';
const RUN_ICON =
  '<svg viewBox="0 0 24 24" width="16" height="16" aria-hidden="true"><circle cx="15" cy="4" r="2" fill="currentColor"/><path d="M6 21l3.5-5 3 2.5L14 13l3 3h3M9 11l3-3 3 1.5L13 13M5 13l4-2" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/></svg>';

/** 말풍선 모양 마커 (아래 꼬리 끝이 좌표). kind: start | end | loop */
function pinElement(kind, color, order) {
  const el = document.createElement("div");
  el.className = `pin pin-${kind}`;
  el.style.setProperty("--pin", color);
  const label = { start: "출발", end: "도착", loop: "출발·도착" }[kind];
  const icon = kind === "end" ? FLAG_ICON : PLAY_ICON;
  el.innerHTML = `${order ? `<b class="pin-order">${order}</b>` : ""}<span class="pin-icon">${icon}</span>${label}`;
  el.title = `${order ? `${order}번 코스 ` : ""}${label}`;
  return el;
}

/** 왕복이라 출발·도착이 같은 곳이면 마커 하나로 (40m 안) */
function samePlace([a1, b1], [a2, b2]) {
  const dy = (a1 - a2) * 111000;
  const dx = (b1 - b2) * 111000 * Math.cos((a1 * Math.PI) / 180);
  return Math.hypot(dx, dy) < 40;
}

/**
 * routes: [[ [lat, lng], ... ], ...]  추천 순서대로 색을 나눠 그림
 * carRoutes: [[ [lat, lng], ... ], ...]  경로 중 차도 부분. 경로 위에 덧그림
 * stations: [{ name, lat, lng, locationNote? }]
 * onStation: 스테이션 마커를 누르면 그 스테이션을 넘김
 * focusRoute: 지도를 맞출 점들 (경로 하나, 또는 여러 경로의 점을 이어 붙인 것)
 */
export default function KakaoMap({ routes, carRoutes, stations, onStation, focusRoute }) {
  const boxRef = useRef(null);
  const [map, setMap] = useState(null);
  const [error, setError] = useState(null);

  useEffect(() => {
    if (!KAKAO_JS_KEY) return;
    let cancelled = false;
    loadKakaoSdk()
      .then((kakao) => {
        if (cancelled) return;
        const m = new kakao.maps.Map(boxRef.current, {
          center: new kakao.maps.LatLng(JEJU_CENTER.lat, JEJU_CENTER.lng),
          level: 10,
          // 사용자가 지도를 끌거나 확대·축소하지 못하게 고정 (경로에 맞춘 범위는 코드로만 바꿈)
          draggable: false,
          disableDoubleClickZoom: true,
        });
        m.setZoomable(false);
        setMap(m);
      })
      .catch((e) => !cancelled && setError(e.message));
    return () => {
      cancelled = true;
    };
  }, []);

  // 추천 경로와 출발·도착 마커
  useEffect(() => {
    if (!map) return;
    const kakao = window.kakao;
    const overlays = [];
    const pin = (kind, color, order, point, z) =>
      new kakao.maps.CustomOverlay({ map, position: toLatLng(kakao, point), content: pinElement(kind, color, order), yAnchor: 1, zIndex: z });
    // 코스가 여러 개면 번호를 붙여 어느 경로의 출발·도착인지 구분
    const numbered = routes.filter((r) => r?.length).length > 1;
    routes.forEach((route, i) => {
      if (!route?.length) return;
      const color = COLORS[i % COLORS.length];
      const order = numbered ? i + 1 : null;
      const first = route[0];
      const last = route[route.length - 1];
      overlays.push(
        // 흰 테두리를 먼저 그려 지도 위에서 경로가 또렷하게
        new kakao.maps.Polyline({ map, path: route.map((p) => toLatLng(kakao, p)), strokeWeight: 8, strokeColor: "#ffffff", strokeOpacity: 0.9 }),
        new kakao.maps.Polyline({ map, path: route.map((p) => toLatLng(kakao, p)), strokeWeight: 5, strokeColor: color, strokeOpacity: 0.95 }),
      );
      if (samePlace(first, last)) {
        overlays.push(pin("loop", color, order, first, 3));
      } else {
        overlays.push(pin("end", color, order, last, 2), pin("start", color, order, first, 3));
      }
    });
    carRoutes.forEach((line) =>
      overlays.push(
        new kakao.maps.Polyline({ map, path: line.map((p) => toLatLng(kakao, p)), strokeWeight: 5, strokeColor: CAR_COLOR, strokeOpacity: 1, zIndex: 1 }),
      ),
    );
    return () => overlays.forEach((o) => o.setMap(null));
  }, [map, routes, carRoutes]);

  // 러닝 스테이션
  useEffect(() => {
    if (!map) return;
    const kakao = window.kakao;
    const overlays = stations.map((s) => {
      const content = document.createElement("button");
      content.type = "button";
      content.className = "station";
      content.onclick = () => onStation(s);
      // 지도를 덜 가리게 배지(RPM)만 보여 주고, 이름·위치 근거는 마우스를 올렸을 때
      content.innerHTML = `<span class="station-badge">${RUN_ICON}<b>RPM</b></span>`;
      content.title = [s.name, s.locationNote].filter(Boolean).join("\n");
      content.setAttribute("aria-label", s.name);
      return new kakao.maps.CustomOverlay({
        map,
        position: new kakao.maps.LatLng(s.lat, s.lng),
        content,
        yAnchor: 1,
        zIndex: 4,
      });
    });
    return () => overlays.forEach((o) => o.setMap(null));
  }, [map, stations, onStation]);

  // 맞출 점들로 지도 범위 맞추기
  const fit = (points) => {
    if (!map || !points?.length) return;
    const kakao = window.kakao;
    const bounds = new kakao.maps.LatLngBounds();
    points.forEach((p) => bounds.extend(toLatLng(kakao, p)));
    map.setBounds(bounds);
  };
  const focusRef = useRef(focusRoute);
  focusRef.current = focusRoute;

  useEffect(() => {
    fit(focusRoute);
  }, [map, focusRoute]); // eslint-disable-line react-hooks/exhaustive-deps

  // 창 크기나 화면 방향이 바뀌면 카카오맵은 크기를 다시 재야 함(relayout). 안 하면 예전 크기로 그려 일부가 잘림 (#27)
  useEffect(() => {
    if (!map) return;
    // 크기가 바뀌면 지도는 왼쪽 위를 고정해서 커진 만큼 가운데가 밀림.
    // 사용자가 옮기거나 확대한 가운데만 기억했다가 relayout 뒤에 다시 맞춤.
    // (idle로 기억하면 창이 바뀐 순간 이미 밀린 가운데를 기억해 버림)
    const kakao = window.kakao;
    let center = map.getCenter();
    const remember = () => (center = map.getCenter());
    kakao.maps.event.addListener(map, "dragend", remember);
    kakao.maps.event.addListener(map, "zoom_changed", remember);
    const observer = new ResizeObserver(() => {
      map.relayout();
      map.setCenter(center);
      fit(focusRef.current);
    });
    observer.observe(boxRef.current);
    return () => {
      observer.disconnect();
      kakao.maps.event.removeListener(map, "dragend", remember);
      kakao.maps.event.removeListener(map, "zoom_changed", remember);
    };
  }, [map]); // eslint-disable-line react-hooks/exhaustive-deps

  let notice = null;
  if (!KAKAO_JS_KEY) notice = "frontend/.env.local에 VITE_KAKAO_JS_KEY를 넣으면 지도가 표시됩니다.";
  else if (error) notice = error;

  return (
    <>
      <div ref={boxRef} className="w-full h-full bg-[#dfe8ea]">
        {notice && <p className="m-0 p-4 text-sm text-muted-foreground">{notice}</p>}
      </div>
      {map && carRoutes.length > 0 && (
        <div className="absolute top-3 left-3 z-10 flex items-center gap-1.5 rounded-md bg-card/95 px-2 py-1 text-xs font-medium text-foreground shadow-sm">
          <span className="w-4 h-1.5 rounded-full" style={{ background: CAR_COLOR }} aria-hidden="true" />
          차도
        </div>
      )}
    </>
  );
}
