// 카카오맵: 추천 경로, 출발·도착점, 러닝 스테이션 표시
import { useEffect, useRef, useState } from "react";
import { JEJU_CENTER, KAKAO_JS_KEY } from "../config.js";

const COLORS = ["#1f6f8b", "#e07a2f", "#3a7d44"];

let sdkPromise = null;
function loadKakaoSdk() {
  if (!sdkPromise) {
    sdkPromise = new Promise((resolve, reject) => {
      const script = document.createElement("script");
      script.src = `https://dapi.kakao.com/v2/maps/sdk.js?appkey=${KAKAO_JS_KEY}&autoload=false`;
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

/**
 * routes: [[ [lat, lng], ... ], ...]  추천 순서대로 색을 나눠 그림
 * stations: [{ name, lat, lng, locationNote? }]
 * focusRoute: 지도를 맞출 경로
 */
export default function KakaoMap({ routes, stations, focusRoute }) {
  const boxRef = useRef(null);
  const [map, setMap] = useState(null);
  const [error, setError] = useState(null);

  useEffect(() => {
    if (!KAKAO_JS_KEY) return;
    let cancelled = false;
    loadKakaoSdk()
      .then((kakao) => {
        if (cancelled) return;
        setMap(
          new kakao.maps.Map(boxRef.current, {
            center: new kakao.maps.LatLng(JEJU_CENTER.lat, JEJU_CENTER.lng),
            level: 10,
          }),
        );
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
    routes.forEach((route, i) => {
      if (!route?.length) return;
      overlays.push(
        new kakao.maps.Polyline({
          map,
          path: route.map((p) => toLatLng(kakao, p)),
          strokeWeight: 5,
          strokeColor: COLORS[i % COLORS.length],
          strokeOpacity: 0.9,
        }),
        new kakao.maps.Marker({ map, position: toLatLng(kakao, route[0]), title: "출발" }),
        new kakao.maps.Marker({ map, position: toLatLng(kakao, route[route.length - 1]), title: "도착" }),
      );
    });
    return () => overlays.forEach((o) => o.setMap(null));
  }, [map, routes]);

  // 러닝 스테이션
  useEffect(() => {
    if (!map) return;
    const kakao = window.kakao;
    const overlays = stations.map((s) => {
      const content = document.createElement("div");
      content.className = "station-label";
      // 좌표가 확정 전 추정값이면 "예시 위치"를 붙이고, 마우스를 올리면 근거를 보여 줌
      content.textContent = `RPM ${s.name}${s.locationNote ? " · 예시 위치" : ""}`;
      if (s.locationNote) content.title = s.locationNote;
      return new kakao.maps.CustomOverlay({
        map,
        position: new kakao.maps.LatLng(s.lat, s.lng),
        content,
        yAnchor: 1.6,
      });
    });
    return () => overlays.forEach((o) => o.setMap(null));
  }, [map, stations]);

  useEffect(() => {
    if (!map || !focusRoute?.length) return;
    const kakao = window.kakao;
    const bounds = new kakao.maps.LatLngBounds();
    focusRoute.forEach((p) => bounds.extend(toLatLng(kakao, p)));
    map.setBounds(bounds);
  }, [map, focusRoute]);

  let notice = null;
  if (!KAKAO_JS_KEY) notice = "frontend/.env.local에 VITE_KAKAO_JS_KEY를 넣으면 지도가 표시됩니다.";
  else if (error) notice = error;

  return (
    <div ref={boxRef} className="map">
      {notice && <p className="map-notice">{notice}</p>}
    </div>
  );
}
