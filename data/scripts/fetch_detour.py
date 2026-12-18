"""올레 7코스 임시 우회 구간을 OSM 도보 길찾기(OSRM)로 받아 data/raw/olle7_detour.json에 저장 (#8)

사용법:
    python data/scripts/fetch_detour.py [--out data/raw/olle7_detour.json]

해안도로 공사로 두머니물 → 법환초 → 제주월드컵경기장 → 서귀포버스터미널로 우회하는데
이 구간 GPX를 구할 수 없어서 경유지를 길찾기로 이었다. 실제 올레 표식 경로와 다를 수 있다.
build_courses.py가 이 파일이 있으면 두머니물에서 끝나는 GPX 뒤에 이어 붙인다.
경로 © OpenStreetMap contributors (ODbL), routing.openstreetmap.de (FOSSGIS).
"""
from __future__ import annotations

import argparse
import json
import urllib.request
from pathlib import Path

# (이름, 위도, 경도). 좌표는 osm_places.json에서 확인
WAYPOINTS = [
    ("두머니물", 33.2308, 126.5066),
    ("법환초등학교", 33.2366, 126.5083),
    ("제주월드컵경기장", 33.2462, 126.5091),
    ("서귀포버스터미널", 33.2491, 126.5083),
]
OSRM = "https://routing.openstreetmap.de/routed-foot/route/v1/foot/"


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", default="data/raw/olle7_detour.json")
    args = ap.parse_args()

    coords = ";".join(f"{lng},{lat}" for _, lat, lng in WAYPOINTS)
    req = urllib.request.Request(OSRM + coords + "?overview=full&geometries=geojson",
                                 headers={"User-Agent": "jeju-run-course-builder"})
    with urllib.request.urlopen(req, timeout=60) as res:
        data = json.load(res)
    if data.get("code") != "Ok":
        raise SystemExit(f"길찾기 실패: {data.get('code')} {data.get('message')}")
    route = data["routes"][0]
    out = {
        "source": "OSRM foot (routing.openstreetmap.de), OpenStreetMap (ODbL)",
        "waypoints": [name for name, _, _ in WAYPOINTS],
        "distanceM": round(route["distance"]),
        "points": [[lat, lng] for lng, lat in route["geometry"]["coordinates"]],
    }
    Path(args.out).write_text(json.dumps(out, ensure_ascii=False), encoding="utf-8")
    print(f"{args.out}: {out['distanceM']}m, 점 {len(out['points'])}개")


if __name__ == "__main__":
    main()
