"""courses.json이 백엔드 Course 레코드 모양과 맞는지 검사한다 (CI에서 실행).

사용법:
    python data/scripts/check_courses.py data/courses.json --tags data/course_tags.csv

검사 항목
- 코스 38개, id 중복 없음
- 필수 필드와 값 범위 (유형, 지역, 좌표가 제주 범위 안인지)
- 경로(route)가 2점 이상이고 모든 점이 제주 범위 안
- course_tags.csv의 id와 courses.json의 id가 같은 집합
- 데이터 메모(notice, routeIncomplete, missingSection)와 출처·확인 날짜(sourceUrl, dataCheckedAt)
- GPX 통계(gpxKm, elevationGainM)가 모든 코스에 있음, officialName·description 문자열
- tags.climb가 elevationGainM / gpxKm(km당 오르막) 기준과 맞음 (기준은 build_courses.py)
- 태그 근거 (#6): 볼거리는 CSV 경유지·길소개에 있는 이름, 계절은 CSV에 근거 단어가 있을 때만,
  바다·섬 코스가 해수욕장을 지나면 여름, 숲길은 해안 방향 없음,
  늦은 오후 주의는 CSV 안내(오후·곶자왈)·흙길 숲길·섬 코스면 반드시 true
- 차량 통행: carTraffic은 carSections(차도 구간)가 있을 때만 true, 구간은 경로 길이 안에서 순서대로 (#7)
- GPX 길이와 CSV 총길이가 10% 넘게 다르면 lengthNote(처리 기록)가 있어야 함. 없으면 경고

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

from build_courses import climb_level  # 오르막 기준을 한 곳(build_courses.py)에서만 관리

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
# 계절 태그의 근거 단어 (CSV 길소개·경유지에 있어야 함)
SEASON_EVIDENCE = {
    "SPRING": ("유채", "봄", "청보리", "벚꽃"),
    "SUMMER": ("해수욕장", "여름", "수국"),
    "AUTUMN": ("가을", "들꽃", "단풍", "억새"),
    "WINTER": ("겨울", "동백", "철새"),
}
DATE_RE = re.compile(r"\d{4}-\d{2}-\d{2}")


def in_jeju(lat: float, lng: float) -> bool:
    return LAT_RANGE[0] <= lat <= LAT_RANGE[1] and LNG_RANGE[0] <= lng <= LNG_RANGE[1]


def haversine_km(a, b) -> float:
    lat1, lng1, lat2, lng2 = map(math.radians, (a[0], a[1], b[0], b[1]))
    h = math.sin((lat2 - lat1) / 2) ** 2 + math.cos(lat1) * math.cos(lat2) * math.sin((lng2 - lng1) / 2) ** 2
    return 6371.0 * 2 * math.asin(math.sqrt(h))


def _norm(text: str) -> str:
    return re.sub(r"[\s·.()\-]", "", text or "")


def check_tag_basis(c: dict, err) -> None:
    """태그가 CSV(길소개·경유지)와 정한 규칙에 맞는지 (#6)."""
    tags = c.get("tags") or {}
    places = " ".join(c.get("waypoints") or []) + " " + (c.get("start") or {}).get("name", "") \
        + " " + (c.get("end") or {}).get("name", "")
    text = f"{c.get('officialName', '')} {c.get('description', '')} {places}"

    for sight in tags.get("sights") or []:
        if _norm(sight) not in _norm(text):
            err(f"볼거리 '{sight}'가 CSV 경유지·길소개에 없음")
    seasons = tags.get("seasons") or []
    for season in seasons:
        if not any(word in text for word in SEASON_EVIDENCE.get(season, ())):
            err(f"계절 {season}의 근거 단어가 CSV에 없음 ({', '.join(SEASON_EVIDENCE.get(season, ()))})")
    if c.get("type") in ("SEA", "ISLAND") and "해수욕장" in places and "SUMMER" not in seasons:
        err("해수욕장을 지나는 바다·섬 코스인데 계절에 SUMMER 없음")
    if c.get("type") == "FOREST" and tags.get("coast"):
        err(f"숲길인데 해안 방향 {tags.get('coast')}")

    sections = tags.get("carSections")
    if not isinstance(sections, list):
        err("tags.carSections가 목록이 아님")
    else:
        if tags.get("carTraffic") != bool(sections):
            err(f"carTraffic {tags.get('carTraffic')}인데 차도 구간 {len(sections)}개")
        gpx_km = c.get("gpxKm") or 0
        prev = -1.0
        for s in sections:
            lo, hi = s.get("fromKm"), s.get("toKm")
            if not (isinstance(lo, (int, float)) and isinstance(hi, (int, float)) and prev <= lo < hi <= gpx_km + 0.1):
                err(f"차도 구간 범위 이상: {s} (경로 {gpx_km}km)")
            if not s.get("road"):
                err(f"차도 구간에 도로 이름 없음: {s}")
            prev = hi if isinstance(hi, (int, float)) else prev

    reasons = []
    if "오후" in (c.get("description") or ""):
        reasons.append("CSV 오후 안내")
    if "곶자왈" in text:
        reasons.append("곶자왈")
    if c.get("type") == "FOREST" and tags.get("surface") == "TRAIL":
        reasons.append("흙길 숲길")
    if c.get("type") == "ISLAND":
        reasons.append("섬(배 시간)")
    if reasons and tags.get("lateAfternoonCaution") is not True:
        err(f"늦은 오후 주의가 true여야 함 ({', '.join(reasons)})")


def check_course(c: dict, errors: list[str], warnings: list[str], noted: list[str]) -> None:
    cid = c.get("id") or "<id 없음>"

    def err(msg: str) -> None:
        errors.append(f"{cid}: {msg}")

    for field in ("id", "name", "officialName", "category", "type", "region"):
        if not c.get(field):
            err(f"{field} 없음")
    # 경로 지점별 값(#17)은 route와 길이가 같아야 구간 자르기에서 쓸 수 있다
    for field in ("routeEle", "routeCoastM"):
        values = c.get(field)
        if values is not None and len(values) != len(c.get("route") or []):
            err(f"{field} 길이 {len(values)} ≠ route 길이 {len(c.get('route') or [])}")
    # 경로 근처 지점과 화장실 (#78)
    for mark in c.get("landmarks") or []:
        if not mark.get("name") or not in_jeju(mark.get("lat", 0), mark.get("lng", 0)):
            err(f"landmarks 값 이상: {mark}")
    for toilet in c.get("toilets") or []:
        if len(toilet) != 2 or not in_jeju(*toilet):
            err(f"toilets 값 이상: {toilet}")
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

    if not isinstance(c.get("description"), str):
        err(f"description이 문자열이 아님: {c.get('description')!r}")
    gpx_km = c.get("gpxKm")
    if not isinstance(gpx_km, (int, float)) or isinstance(gpx_km, bool) or gpx_km <= 0:
        err(f"gpxKm 값 이상: {gpx_km!r}")
    gain = c.get("elevationGainM")
    if not isinstance(gain, int) or isinstance(gain, bool) or gain < 0:
        err(f"elevationGainM 값 이상: {gain!r}")
    if isinstance(gain, int) and isinstance(gpx_km, (int, float)) and gpx_km > 0 and isinstance(c.get("tags"), dict):
        expected = climb_level(gain, gpx_km)
        if c["tags"].get("climb") != expected:
            err(f"tags.climb {c['tags'].get('climb')}가 km당 오르막 {gain / gpx_km:.1f}m 기준({expected})과 다름")
    length_note = c.get("lengthNote")
    if length_note is not None and (not isinstance(length_note, str) or not length_note.strip()):
        err(f"lengthNote는 빈 값이 아닌 문자열이어야 함: {length_note!r}")

    check_tag_basis(c, err)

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

    # AI 소개글(#26): 있으면 빈 값이 아닌 문자열, 경관 포인트 이름은 경유지·볼거리에 있는 것만
    intro = c.get("intro")
    if intro is not None and (not isinstance(intro, str) or not intro.strip()):
        err(f"intro는 빈 값이 아닌 문자열이어야 함: {intro!r}")
    allowed = set(c.get("waypoints") or []) | set((c.get("tags") or {}).get("sights") or [])
    for p in c.get("scenicPoints") or []:
        if not isinstance(p, dict) or p.get("name") not in allowed or not str(p.get("note") or "").strip():
            err(f"scenicPoints 항목 이상 (이름은 경유지·볼거리 중 하나, note 필수): {p!r}")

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

    # gpxKm은 GPX 전체 점으로 잰 값. 없으면 줄인 route로 잰다
    measured = gpx_km if isinstance(gpx_km, (int, float)) and gpx_km > 0 else \
        sum(haversine_km(route[i], route[i + 1]) for i in range(len(route) - 1))
    if isinstance(length, (int, float)) and length > 0 and abs(measured - length) / length > LENGTH_WARN_RATIO:
        msg = f"{cid}: GPX {measured:.1f}km, CSV 총길이 {length}km (차이 10% 초과)"
        if length_note:
            noted.append(f"{msg} → {length_note}")
        else:
            warnings.append(f"{msg}, 처리 기록(lengthNote) 없음")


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
    noted: list[str] = []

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
        check_course(c, errors, warnings, noted)

    if args.tags:
        with args.tags.open(encoding="utf-8-sig", newline="") as f:
            tag_ids = {row["id"] for row in csv.DictReader(f)}
        only_json = sorted(set(ids) - tag_ids)
        only_tags = sorted(tag_ids - set(ids))
        if only_json:
            errors.append(f"course_tags.csv에 없는 코스: {only_json}")
        if only_tags:
            errors.append(f"courses.json에 없는 태그 행: {only_tags}")

    for n in noted:
        print(f"기록됨  {n}")
    for w in warnings:
        print(f"경고  {w}")
    for e in errors:
        print(f"오류  {e}")
    print(f"코스 {len(courses)}개 검사 · 오류 {len(errors)} · 경고 {len(warnings)} · 길이 차이 기록됨 {len(noted)}")
    return 1 if errors else 0


if __name__ == "__main__":
    sys.exit(main())
