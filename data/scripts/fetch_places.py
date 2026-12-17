"""OpenStreetMap의 이름 있는 장소와 화장실을 Overpass API로 받아 data/raw/osm_places.json에 저장 (#78)

사용법:
    python data/scripts/fetch_places.py [--out data/raw/osm_places.json]

build_courses.py가 이 파일로 코스마다 경로 근처 지점(landmarks)과 화장실(toilets)을 넣는다.
데이터 © OpenStreetMap contributors (ODbL). 원본은 git에 넣지 않고 계산 결과만 courses.json에 넣는다.
"""
from __future__ import annotations

import argparse
import json
import urllib.parse
import urllib.request
from pathlib import Path

from fetch_coastline import BBOX, OVERPASS

_B = ",".join(map(str, BBOX))
# 장소 종류 태그가 있고 이름이 있는 것 전부 (경유지 이름과 맞춰 보는 데 씀) + 이름 없는 화장실
_KEYS = ("natural", "tourism", "historic", "harbour", "leisure", "amenity", "man_made", "place", "landuse", "office", "shop", "highway")
QUERY = ("[out:json][timeout:180];("
         + "".join(f'node["name"]["{k}"]({_B});' for k in _KEYS)
         + "".join(f'way["name"]["{k}"]({_B});' for k in _KEYS if k != "highway")
         + f'nwr["amenity"="toilets"]({_B});'
         + ");out center tags;")


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", default="data/raw/osm_places.json")
    args = ap.parse_args()
    req = urllib.request.Request(OVERPASS, data=urllib.parse.urlencode({"data": QUERY}).encode(),
                                 headers={"User-Agent": "jeju-run-course-builder"})
    with urllib.request.urlopen(req, timeout=240) as res:
        data = json.load(res)
    places, seen = [], set()
    for e in data.get("elements", []):
        c = e.get("center") or e
        if "lat" not in c or (e["type"], e["id"]) in seen:
            continue
        seen.add((e["type"], e["id"]))
        tags = {k: v for k, v in e["tags"].items() if k in _KEYS or k == "access"}
        places.append({"name": e["tags"].get("name:ko") or e["tags"].get("name"),
                       "lat": round(c["lat"], 6), "lng": round(c["lon"], 6), "tags": tags})
    places.sort(key=lambda p: (p["lat"], p["lng"], p["name"] or ""))
    Path(args.out).write_text(json.dumps({"source": "OpenStreetMap (ODbL)", "places": places}, ensure_ascii=False), encoding="utf-8")
    print(f"장소 {len(places)}개 (화장실 {sum(p['tags'].get('amenity') == 'toilets' for p in places)}개) → {args.out}")


if __name__ == "__main__":
    main()
