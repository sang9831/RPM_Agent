"""CSV(제주특별자치도 길관광정보) + GPX 38개 + 직접 분류한 태그 → courses.json

사용법:
    python data/scripts/build_courses.py --raw data/raw --out data/courses.json

TODO
- CSV 실제 컬럼명 확인 후 COLUMN_MAP 수정
- 한라산둘레길 3구간(0.2km/1시간) GPX 거리로 재확인
- 올레 7코스 경로 변경 구간 확인
"""
from __future__ import annotations

import argparse
import csv
import json
import math
import xml.etree.ElementTree as ET
from pathlib import Path

# CSV 컬럼 → 내부 필드 (실제 CSV 헤더에 맞춰 수정)
COLUMN_MAP = {
    "길명": "name",
    "길소개": "description",
    "총길이": "lengthKm",
    "총소요시간": "walkTime",
    "시작지점명": "startName",
    "시작지점도로명주소": "startAddress",
    "종료지점명": "endName",
    "종료지점도로명주소": "endAddress",
    "경로정보": "waypoints",
}

GPX_NS = {"g": "http://www.topografix.com/GPX/1/1"}


def haversine_km(a: tuple[float, float], b: tuple[float, float]) -> float:
    lat1, lng1 = map(math.radians, a)
    lat2, lng2 = map(math.radians, b)
    h = math.sin((lat2 - lat1) / 2) ** 2 + math.cos(lat1) * math.cos(lat2) * math.sin((lng2 - lng1) / 2) ** 2
    return 6371 * 2 * math.asin(math.sqrt(h))


def read_gpx(path: Path) -> list[dict]:
    root = ET.parse(path).getroot()
    points = []
    for pt in root.iterfind(".//g:trkpt", GPX_NS):
        ele = pt.find("g:ele", GPX_NS)
        points.append({
            "lat": float(pt.get("lat")),
            "lng": float(pt.get("lon")),
            "ele": float(ele.text) if ele is not None else None,
        })
    return points


def route_stats(points: list[dict]) -> dict:
    dist = 0.0
    gain = 0.0
    for p, q in zip(points, points[1:]):
        dist += haversine_km((p["lat"], p["lng"]), (q["lat"], q["lng"]))
        if p["ele"] is not None and q["ele"] is not None and q["ele"] > p["ele"]:
            gain += q["ele"] - p["ele"]
    climb = "LOW" if gain < 100 else "MID" if gain < 300 else "HIGH"
    return {"gpxKm": round(dist, 2), "elevationGainM": round(gain), "climb": climb}


def load_tags(path: Path) -> dict[str, dict]:
    if not path.exists():
        return {}
    with path.open(encoding="utf-8-sig") as f:
        return {row["id"]: row for row in csv.DictReader(f)}


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--raw", default="data/raw")
    ap.add_argument("--out", default="data/courses.json")
    args = ap.parse_args()

    raw = Path(args.raw)
    tags = load_tags(raw / "course_tags.csv")
    courses = []

    with (raw / "jeju_trails.csv").open(encoding="utf-8-sig") as f:
        for row in csv.DictReader(f):
            item = {COLUMN_MAP[k]: v for k, v in row.items() if k in COLUMN_MAP}
            course_id = item["name"]  # TODO: 길명 → 코스 ID(olle-14, dulle-1 ...) 규칙 정의
            gpx_path = raw / "gpx" / f"{course_id}.gpx"
            points = read_gpx(gpx_path) if gpx_path.exists() else []
            item.update({"id": course_id, "route": [[p["lat"], p["lng"]] for p in points]})
            if points:
                item.update(route_stats(points))
            item["tags"] = tags.get(course_id, {})
            courses.append(item)

    Path(args.out).write_text(json.dumps({"courses": courses}, ensure_ascii=False, indent=2), encoding="utf-8")
    print(f"{len(courses)} courses → {args.out}")


if __name__ == "__main__":
    main()
