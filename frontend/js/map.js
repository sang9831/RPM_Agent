// 카카오맵: 추천 경로, 출발·도착점, 러닝 스테이션 표시
const MapView = {
  map: null,
  overlays: [],
  colors: ["#1f6f8b", "#e07a2f", "#3a7d44"],

  init() {
    const { KAKAO_JS_KEY, JEJU_CENTER } = window.APP_CONFIG;
    if (!KAKAO_JS_KEY) {
      document.getElementById("map").textContent = "config.js에 카카오맵 키를 넣으면 지도가 표시됩니다.";
      return Promise.resolve();
    }
    return new Promise((resolve) => {
      const script = document.createElement("script");
      script.src = `https://dapi.kakao.com/v2/maps/sdk.js?appkey=${KAKAO_JS_KEY}&autoload=false`;
      script.onload = () =>
        kakao.maps.load(() => {
          this.map = new kakao.maps.Map(document.getElementById("map"), {
            center: new kakao.maps.LatLng(JEJU_CENTER.lat, JEJU_CENTER.lng),
            level: 10,
          });
          resolve();
        });
      document.head.appendChild(script);
    });
  },

  clear() {
    this.overlays.forEach((o) => o.setMap(null));
    this.overlays = [];
  },

  /** route: [[lat, lng], ...] */
  drawRoute(route, index) {
    if (!this.map || !route?.length) return;
    const path = route.map(([lat, lng]) => new kakao.maps.LatLng(lat, lng));
    const line = new kakao.maps.Polyline({
      map: this.map,
      path,
      strokeWeight: 5,
      strokeColor: this.colors[index % this.colors.length],
      strokeOpacity: 0.9,
    });
    this.overlays.push(line);
    this.addMarker(route[0], "출발");
    this.addMarker(route[route.length - 1], "도착");
  },

  addMarker([lat, lng], title) {
    if (!this.map) return;
    const marker = new kakao.maps.Marker({ map: this.map, position: new kakao.maps.LatLng(lat, lng), title });
    this.overlays.push(marker);
  },

  drawStations(stations) {
    if (!this.map) return;
    stations.forEach((s) => {
      new kakao.maps.CustomOverlay({
        map: this.map,
        position: new kakao.maps.LatLng(s.lat, s.lng),
        content: `<div style="padding:4px 8px;background:#1d2a2f;color:#fff;border-radius:8px;font-size:12px">RPM ${s.name}</div>`,
        yAnchor: 1.6,
      });
    });
  },

  focus(route) {
    if (!this.map || !route?.length) return;
    const bounds = new kakao.maps.LatLngBounds();
    route.forEach(([lat, lng]) => bounds.extend(new kakao.maps.LatLng(lat, lng)));
    this.map.setBounds(bounds);
  },
};
