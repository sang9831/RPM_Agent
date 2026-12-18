import { useEffect, useRef, useState } from "react";
import { Search } from "lucide-react";
import { loadKakaoSdk } from "./KakaoMap.jsx";
import Modal from "./Modal.jsx";
import { Button } from "./ui/button.jsx";
import { Input } from "./ui/input.jsx";

/** 제주 안에서만 찾도록 검색 범위를 섬 둘레로 제한 */
const JEJU_SW = [33.1, 126.1];
const JEJU_NE = [33.6, 127.0];

/** 장소 이름 + 주소를 신청서에 저장할 한 줄로 */
const toText = (p) => `${p.place_name} (${p.road_address_name || p.address_name})`;

/**
 * 기어 드롭 받을·회수 장소를 카카오맵 장소 검색으로 고르는 창.
 * 결과를 누르면 지도에 표시하고, 저장하면 "이름 (주소)" 문자열을 onSave로 넘김.
 */
export default function PlaceSearch({ title, onSave, onClose }) {
  const [query, setQuery] = useState("");
  const [results, setResults] = useState(null); // null = 아직 검색 전
  const [picked, setPicked] = useState(null);
  const [error, setError] = useState("");
  const kakaoRef = useRef(null);
  const boxRef = useRef(null);
  const mapRef = useRef(null);
  const markerRef = useRef(null);

  useEffect(() => {
    loadKakaoSdk().then((k) => (kakaoRef.current = k), () => setError("카카오맵을 불러오지 못했어요."));
  }, []);

  // 고른 장소를 작은 지도에 표시 (지도는 처음 고를 때 만듦)
  useEffect(() => {
    const kakao = kakaoRef.current;
    if (!picked || !kakao || !boxRef.current) return;
    const pos = new kakao.maps.LatLng(Number(picked.y), Number(picked.x));
    if (!mapRef.current) {
      mapRef.current = new kakao.maps.Map(boxRef.current, { center: pos, level: 4 });
      markerRef.current = new kakao.maps.Marker({ map: mapRef.current, position: pos });
    } else {
      mapRef.current.setCenter(pos);
      markerRef.current.setPosition(pos);
    }
  }, [picked]);

  function search(e) {
    e.preventDefault();
    const kakao = kakaoRef.current;
    if (!kakao || !query.trim()) return;
    const bounds = new kakao.maps.LatLngBounds(
      new kakao.maps.LatLng(...JEJU_SW),
      new kakao.maps.LatLng(...JEJU_NE),
    );
    new kakao.maps.services.Places().keywordSearch(
      query.trim(),
      (data, status) => {
        if (status === kakao.maps.services.Status.ERROR) {
          setError("검색하지 못했어요. 잠시 후 다시 시도해 주세요.");
          return;
        }
        setError("");
        setResults(status === kakao.maps.services.Status.OK ? data : []);
        setPicked(null);
      },
      { bounds, size: 10 },
    );
  }

  return (
    <Modal label={title} open onClose={onClose}>
      <div className="space-y-3">
        <h2 className="m-0 text-lg font-bold text-foreground">{title}</h2>
        <form onSubmit={search} className="flex gap-2">
          <Input
            autoFocus
            aria-label="장소 검색어"
            placeholder="숙소 이름, 주소, 가게 이름"
            value={query}
            onChange={(e) => setQuery(e.target.value)}
          />
          <Button type="submit" aria-label="검색">
            <Search className="h-4 w-4" />
          </Button>
        </form>

        {error && <p className="m-0 text-xs font-medium text-warn" role="alert">{error}</p>}
        {results?.length === 0 && <p className="m-0 text-sm text-muted-foreground">제주에서 찾은 장소가 없어요.</p>}

        {results?.length > 0 && (
          <ul className="m-0 p-0 list-none max-h-56 overflow-y-auto border border-border rounded-xl divide-y divide-border">
            {results.map((p) => (
              <li key={p.id}>
                <button
                  type="button"
                  onClick={() => setPicked(p)}
                  className={`w-full text-left px-3 py-2 text-sm cursor-pointer ${picked?.id === p.id ? "bg-sea/10" : "hover:bg-muted"}`}
                >
                  <div className="font-medium text-foreground">{p.place_name}</div>
                  <div className="text-xs text-muted-foreground">{p.road_address_name || p.address_name}</div>
                </button>
              </li>
            ))}
          </ul>
        )}

        <div ref={boxRef} className={picked ? "h-44 rounded-xl border border-border" : "hidden"} />

        <div className="flex justify-end gap-2 pt-1">
          <Button type="button" disabled={!picked} onClick={() => onSave(toText(picked))}>
            이 장소로 저장
          </Button>
          <Button type="button" variant="secondary" onClick={onClose}>
            닫기
          </Button>
        </div>
      </div>
    </Modal>
  );
}
