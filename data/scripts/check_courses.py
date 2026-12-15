"""courses.json이 백엔드 Course 레코드 모양과 맞는지 검사한다 (CI에서 실행).

사용법:
    python data/scripts/check_courses.py data/courses.json --tags data/course_tags.csv

검사 항목
- 코스 38개, id 중복 없음
- 필수 필드와 값 범위 (유형, 지역, 좌표가 제주 범위 안인지)
- 경로(route)가 2점 이상이고 모든 점이 제주 범위 안
- course_tags.csv의 id와 courses.json의 id가 같은 집합
- 데이터 메모(notice, routeIncomplete, missingSection)와 출처·확인 날짜(sourceUrl, dataCheckedAt)

오류가 하나라도 있으면 종료 코드 1. 경고(GPX 길이와 CSV 총길이 차이 등)는 출력만 한다.
"""
from __future__ import annotations

import argparse
import csv
import json
import math
import re
import sys
from pathlib import Path

EXPECTED_COUNT = 38
CATEGORIES = {"OLLE", "DULLE"}
TYPES = {"SEA", "FOREST", "ISLAND"}
REGIONS = {"JEJU_EAST", "JEJU_WEST", "SEOGWIPO_EAST", "SEOGWIPO_WEST", "CHUJA"}
CLIMBS = {"LOW", "MID", "HIGH", None}
COASTS = {"EAST", "WEST", None}
SEASONS = {"SPRING", "SUMMER", "AUTUMN", "WINTER"}
SURFACES = {"PAVED", "ROCKY", "TRAIL", None}
# 제주 본섬·부속섬·추자도를 덮는 범위
LAT_RANGE = (33.0, 34.1)
LNG_RANGE = (126.0, 127.1)
LENGTH_WARN_RATIO = 0.10
DATE_RE = re.compile(r"\d{4}-\d{2}-\d{2}")


def in_jeju(lat: float, lng: float) -> bool:
    return LAT_RANGE[0] <= lat <= LAT_RANGE[1] and LNG_RANGE[0] <= lng <= LNG_RANGE[1]


def haversine_km(a, b) -> float:
    lat1, lng1, lat2, lng2 = map(math.radians, (a[0], a[1], b[0], b[1]))
    h = math.sin((lat2 - lat1) / 2) ** 2 + math.cos(lat1) * math.cos(lat2) * math.sin((lng2 - lng1) / 2) ** 2
    return 6371.0 * 2 * math.asin(math.sqrt(h))


def check_course(c: dict, errors: list[str], warnings: list[str]) -> None:
    cid = c.get("id") or "<id 없음>"

    def err(msg: str) -> None:
        errors.append(f"{cid}: {msg}")

    for field in ("id", "name", "category", "type", "region"):
        if not c.get(field):
            err(f"{field} 없음")
    if c.get("category") not in CATEGORIES:
        err(f"category 값 이상: {c.get('category')}")
    if c.get("type") not in TYPES:
        err(f"type 값 이상: {c.get('type')}")
    if c.get("region") not in REGIONS:
        err(f"region 값 이상: {c.get('region')}")

    length = c.get("lengthKm")
    if not isinstance(length, (int, float)) or length <= 0:
        err(f"lengthKm 값 이상: {length}")
    if not isinstance(c.get("walkMinutes"), int) or c["walkMinutes"] <= 0:
        err(f"walkMinutes 값 이상: {c.get('walkMinutes')}")

    notice = c.get("notice")
    if notice is not None and (not isinstance(notice, str) or not notice.strip()):
        err(f"notice는 빈 값이 아닌 문자열이어야 함: {notice!r}")
    incomplete = c.get("routeIncomplete", False)
    if not isinstance(incomplete, bool):
        err(f"routeIncomplete가 true/false가 아님: {incomplete!r}")
    elif incomplete and not (c.get("missingSection") and notice):
        err("routeIncomplete인데 missingSection 또는 notice가 없음")
    if not isinstance(c.get("dataCheckedAt"), str) or not DATE_RE.fullmatch(c["dataCheckedAt"]):
        err(f"dataCheckedAt이 YYYY-MM-DD가 아님: {c.get('dataCheckedAt')!r}")
    if not str(c.get("sourceUrl") or "").startswith("https://"):
        err(f"sourceUrl 없음 또는 https 아님: {c.get('sourceUrl')!r}")

    for key in ("start", "end"):
        p = c.get(key) or {}
        if not p.get("name"):
            err(f"{key}.name 없음")
        lat, lng = p.get("lat"), p.get("lng")
        if not isinstance(lat, (int, float)) or not isinstance(lng, (int, float)) or not in_jeju(lat, lng):
            err(f"{key} 좌표가 제주 범위 밖: {lat}, {lng}")

    tags = c.get("tags")
    if not isinstance(tags, dict):
        err("tags 없음")
    else:
        if tags.get("climb") not in CLIMBS:
            err(f"tags.climb 값 이상: {tags.get('climb')}")
        if tags.get("coast") not in COASTS:
            err(f"tags.coast 값 이상: {tags.get('coast')}")
        if tags.get("surface") not in SURFACES:
            err(f"tags.surface 값 이상: {tags.get('surface')}")
        bad_seasons = set(tags.get("seasons") or []) - SEASONS
        if bad_seasons:
            err(f"tags.seasons 값 이상: {sorted(bad_seasons)}")
        for b in ("carTraffic", "lateAfternoonCaution"):
            if not isinstance(tags.get(b), bool):
                err(f"tags.{b}가 true/false가 아님")
        if tags.get("climb") is None:
            warnings.append(f"{cid}: 오르막(climb) 값 없음")

    route = c.get("route")
    if not isinstance(route, list) or len(route) < 2:
        err("route가 2점 미만")
        return
    outside = [p for p in route if not (isinstance(p, list) and len(p) >= 2 and in_jeju(p[0], p[1]))]
    if outside:
        err(f"route 점 {len(outside)}개가 형식이 틀리거나 제주 범위 밖 (예: {outside[0]})")
        return

    gpx_km = sum(haversine_km(route[i], route[i + 1]) for i in range(len(route) - 1))
    if isinstance(length, (int, float)) and length > 0 and abs(gpx_km - length) / length > LENGTH_WARN_RATIO:
        warnings.append(f"{cid}: 경로 길이 {gpx_km:.1f}km, CSV 총길이 {length}km (차이 10% 초과)")


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("courses", type=Path)
    ap.add_argument("--tags", type=Path, help="course_tags.csv (id 집합 비교)")
    ap.add_argument("--count", type=int, default=EXPECTED_COUNT)
    args = ap.parse_args()

    data = json.loads(args.courses.read_text(encoding="utf-8"))
    courses = data.get("courses") if isinstance(data, dict) else data
    errors: list[str] = []
    warnings: list[str] = []

    if not isinstance(courses, list):
        print("courses 배열이 없어요", file=sys.stderr)
        return 1

    ids = [c.get("id") for c in courses]
    if len(courses) != args.count:
        errors.append(f"코스 수가 {args.count}개가 아니라 {len(courses)}개")
    dupes = sorted({i for i in ids if ids.count(i) > 1})
    if dupes:
        errors.append(f"id 중복: {dupes}")

    for c in courses:
        check_course(c, errors, warnings)

    if args.tags:
        with args.tags.open(encoding="utf-8-sig", newline="") as f:
            tag_ids = {row["id"] for row in csv.DictReader(f)}
        only_json = sorted(set(ids) - tag_ids)
        only_tags = sorted(tag_ids - set(ids))
        if only_json:
            errors.append(f"course_tags.csv에 없는 코스: {only_json}")
        if only_tags:
            errors.append(f"courses.json에 없는 태그 행: {only_tags}")

    for w in warnings:
        print(f"경고  {w}")
    for e in errors:
        print(f"오류  {e}")
    print(f"코스 {len(courses)}개 검사 · 오류 {len(errors)} · 경고 {len(warnings)}")
    return 1 if errors else 0


if __name__ == "__main__":
    sys.exit(main())
