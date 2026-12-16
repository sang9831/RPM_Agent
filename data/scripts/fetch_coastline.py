"""OpenStreetMap 해안선(natural=coastline)을 Overpass API로 받아 data/raw/osm_coastline.json에 저장 (#17)

사용법:
    python data/scripts/fetch_coastline.py [--out data/raw/osm_coastline.json]

build_courses.py가 이 파일로 경로 지점마다 해안선까지 거리(routeCoastM)를 계산한다.
범위: 제주 본섬과 우도·가파도·마라도·추자도 (위도 33.0~34.05, 경도 126.0~127.0)
데이터 © OpenStreetMap contributors (ODbL). 원본은 git에 넣지 않고 계산 결과만 courses.json에 넣는다.
"""
from __future__ import annotations

import argparse
import json
import urllib.parse
import urllib.request
from pathlib import Path

OVERPASS = "https://overpass-api.de/api/interpreter"
BBOX = (33.0, 126.0, 34.05, 127.0)  # 남, 서, 북, 동
QUERY = f'[out:json][timeout:120];way["natural"="coastline"]({",".join(map(str, BBOX))});out geom;'


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", default="data/raw/osm_coastline.json")
    args = ap.parse_args()
    req = urllib.request.Request(OVERPASS, data=urllib.parse.urlencode({"data": QUERY}).encode(),
                                 headers={"User-Agent": "jeju-run-course-builder"})
    with urllib.request.urlopen(req, timeout=180) as res:
        data = json.load(res)
    lines = [[[round(p["lat"], 6), round(p["lon"], 6)] for p in w["geometry"]]
             for w in data.get("elements", []) if w.get("geometry")]
    Path(args.out).write_text(json.dumps({"source": "OpenStreetMap natural=coastline (ODbL)",
                                          "bbox": BBOX, "lines": lines}), encoding="utf-8")
    print(f"해안선 {len(lines)}개 선, 점 {sum(map(len, lines))}개 → {args.out}")


if __name__ == "__main__":
    main()
