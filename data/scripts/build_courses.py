"""CSV(제주특별자치도 길관광정보) + GPX 38개 + 직접 분류한 태그 → courses.json

사용법:
    python data/scripts/build_courses.py --raw data/raw --out data/courses.json

입력:
    data/raw/jeju_trails.csv        제주특별자치도_길관광정보.csv (UTF-8, CP949도 읽음)
    data/raw/gpx/<원본 파일명>.gpx   내려받은 이름 그대로 넣는다. 어떤 파일을 어떤 코스에 쓰는지는 COURSE_GPX가 정한다.
    data/raw/osm_coastline.json     (선택) OSM 해안선. fetch_coastline.py로 받는다. 있으면 경로 지점마다
                                    해안선까지 거리(routeCoastM)를 넣는다 (#17). © OpenStreetMap contributors (ODbL)
    data/raw/osm_places.json        (선택) OSM 장소·화장실. fetch_places.py로 받는다. 있으면 경로 근처 지점 이름(landmarks)과
                                    화장실(toilets)을 넣는다 (#78). © OpenStreetMap contributors (ODbL)
    data/olle7_detour.json          올레 7코스 우회 구간. 손으로 따라 그린 좌표 (git에 포함, #8)
    data/course_tags.csv            직접 분류한 태그 (git에 포함). 목록 값은 ;로 구분
                                    carSections(차도 구간)는 "시작km-끝km 도로이름"을 ;로 구분.
                                    km는 GPX 경로 시작점부터 잰 거리(gpxKm 기준). 2026-12-22 OpenStreetMap 도로
                                    (차도: trunk~tertiary)와 GPX를 겹쳐 15m 안에서 200m 넘게 이어지는 구간을 기록 (#7).
                                    도로 데이터 © OpenStreetMap contributors (ODbL)

출력: backend Course 레코드(com.rpm.jejurun.course.Course)와 같은 모양의 courses.json

GPX ↔ CSV 대응은 2026-12-15에 파일을 하나씩 대조해 정했다.
- 방향이 CSV와 반대인 5개는 뒤집는다 (REVERSE).
- 트랙 순서가 섞인 둘레길 4·7구간은 순서대로 다시 잇는다 (SEGMENT_ORDER).
- 올레 7코스는 해안도로 공사로 서귀포버스터미널까지 임시 우회 중이다 (2028년 월평 복구 예정).
  가진 GPX는 모두 원래 경로(월평)라서 두머니물까지만 쓰고, 두머니물 → 터미널 약 3km는 비어 있다.

거리를 GPX로 바꾼 코스(LENGTH_FROM_GPX)는 CSV 소요시간도 믿을 수 없어서,
같은 분류(올레/둘레길) 다른 코스의 km당 소요시간 중앙값으로 다시 계산한다.

  우회 구간 GPX는 구할 수 없어서 카카오맵의 올레 7코스 표시를 보고 손으로 따라 그린 좌표(data/olle7_detour.json)를
  두머니물 뒤에 이어 붙인다 (#8). 이 파일이 없으면 두머니물까지만 쓰고 routeIncomplete로 표시한다.
  따라 그린 점에는 고도가 없어 두머니물 고도로 채운다.
"""
from __future__ import annotations

import argparse
import csv
import json
import math
import re
import statistics
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

# CSV 컬럼 → 내부 필드
COLUMN_MAP = {
    "길명": "name",
    "길소개": "description",
    "총길이": "lengthKm",
    "총소요시간": "walkTime",
    "시작지점명": "startName",
    "시작지점도로명주소": "startAddress",
    "종료지점명": "endName",
    "종료지점소재지도로명주소": "endAddress",
    "경로정보": "waypoints",
}

GPX_NS = {"g": "http://www.topografix.com/GPX/1/1"}

# 모든 코스에 붙는 출처와 확인 날짜 (CSV ↔ GPX 대응과 이상 코스를 하나씩 확인한 날)
SOURCE_URL = "https://www.data.go.kr/data/15017321/standard.do"
DATA_CHECKED_AT = "2026-12-15"

# ---------------------------------------------------------------------------
# 코스 ID → GPX 파일 (data/raw/gpx/ 안의 원본 파일명). CSV 38행과 일대일.
# ---------------------------------------------------------------------------
COURSE_GPX: dict[str, str] = {
    "olle-1": "제주올레길 01구간 (시흥-광치기).gpx",
    "olle-1-1": "제주올레길 01-1구간 (우도).gpx",
    "olle-2": "제주올레길 02구간 (광치기-온평).gpx",
    "olle-3a": "3A코스 온평포구-김영갑갤러리-표선해수욕장 20.9km.gpx",
    "olle-3b": "3B코스 온평-신산리-표선해수욕장 14.5km.gpx",
    "olle-4": "제주올레길 04구간 (표선-남원).gpx",
    "olle-5": "제주올레길 05구간 (남원-쇠소깍).gpx",
    "olle-6": "제주올레길 06구간 (쇠소깍-외돌개).gpx",
    "olle-7": "제주올레 7코스__20220108_1407.gpx",  # 원래 경로 실측 기록. 두머니물까지만 사용
    "olle-7-1": "7-1코스 서귀포터미널-고근산정상-서귀포올레센터 15.7km.gpx",
    "olle-8": "제주올레길 08구간 (월평-대평).gpx",
    "olle-9": "제주올레길 09구간 (대평-화순).gpx",
    "olle-10": "10코스 화순금모래-섯알오름-하모체육공원 15.6km.gpx",
    "olle-10-1": "제주올레길 10-1구간 (가파도).gpx",
    "olle-11": "제주올레길 11구간 (모슬포-무릉).gpx",
    "olle-12": "제주올레길 12구간 (무릉-용수).gpx",
    "olle-13": "제주올레길 13구간 (용수-저지).gpx",
    "olle-14": "제주올레길 14구간 (저지-한림).gpx",
    "olle-14-1": "제주올레길 14-1구간 (저지-무릉).gpx",  # 이름과 달리 끝점은 오설록 부근 = CSV와 일치
    "olle-15a": "제주올레길 15-A구간 (한림-고내).gpx",
    "olle-15b": "제주올레길 15-B구간 (한림-고내).gpx",
    "olle-16": "제주올레길 16구간 (고내-광령).gpx",
    "olle-17": "제주올레길 17구간 (광령-산지천).gpx",
    "olle-18": "제주올레길 18구간 (산지천-조천).gpx",
    "olle-18-1": "18-1코스 추자면사무소-돈대산-신양항 11.4km.gpx",
    "olle-18-2": "18-2코스 신양항-대왕산-추자면사무소 10.2km.gpx",
    "olle-19": "제주올레길 19구간 (조천-김녕).gpx",
    "olle-20": "제주올레길 20구간 (김녕-하도).gpx",
    "olle-21": "제주올레길 21구간 (하도-종달).gpx",
    # 둘레길은 2026-12-21 새로 받은 파일 (Locus Map 기록). 예전 파일보다 구간 끝이 서로 맞물리고 공식 길이에 가까움
    "dulle-1": "1구간_천아숲길.gpx",
    "dulle-2": "2구간_돌오름길.gpx",
    "dulle-3": "3구간_산림휴양길.gpx",
    "dulle-4": "4구간_동백길.gpx",
    "dulle-5": "5구간_수악길.gpx",
    "dulle-6": "6구간_시험림길.gpx",
    "dulle-7": "7구간_사려니숲길.gpx",
    "dulle-8": "8구간_절물조릿대길.gpx",
    "dulle-9": "9구간_숯모르편백숲길.gpx",
}

# 쓰지 않는 파일 (중복이거나 예전 버전). gpx 폴더에 있어도 경고하지 않는다.
EXCLUDED_GPX: dict[str, str] = {
    "제주올레길 03구간 (온평-표선).gpx": "3A 새 파일과 같은 경로",
    "제주올레길 07구간 (외돌개-월평).gpx": "7코스 예전 파일, 2022 실측 기록으로 대체",
    "7코스 서귀포올레센터-올레요쉼터-월평마을 17.6km.gpx": "7코스 원래 경로(손으로 그림), 2022 실측 기록으로 대체",
    "올레7코스.gpx": "2010년 기록, 외돌개 출발 옛 경로",
    "제주올레길 07-1구간 (월드컵경기장-외돌개).gpx": "7-1 예전 파일, 여행자센터 직전에서 끝남",
    "제주올레길 10구간 (화순-모슬포).gpx": "점 11개뿐인 잘린 트랙",
    "제주올레길 18-1코스 (추자면사무소-봉글레산-추자등개-돈대산-신항만).gpx": "18-1 새 파일로 대체",
    "제주올레길 18-1코스 (추자면사무소-봉글레산-돈대산-신항만-추자면사무소).gpx": "18-1에 면사무소 복귀 구간이 붙은 파일",
    "한라산둘레길 1구간 (천아숲길).gpx": "예전 파일, 돌오름 앞까지 2구간을 1.2km 더 감",
    "한라산둘레길 2구간 (돌오름길).gpx": "예전 파일, 보림농장 삼거리~돌오름 2.5km 빠짐",
    "한라산둘레길 3구간 (자연휴양길).gpx": "예전 파일, 휴양림 안 순환길이고 법정사에 닿지 않음",
    "한라산둘레길 4구간 (동백길).gpx": "예전 파일, 끝 0.9km가 돈내코가 아닌 쪽으로 빠짐",
    "한라산둘레길 5구간 (수악산).gpx": "예전 파일, 이승악을 지나 6구간 쪽으로 4km 더 감",
    "한라산둘레길 6구간 (시험림길) (국가숲길-산림청).gpx": "예전 파일, 이승악 쪽 끝 2km 빠짐",
    "한라산둘레길 7구간 (사려니숲길) (국가숲길-산림청).gpx": "예전 파일, 갈래길이 섞여 13.8km",
    "한라산둘레길 8구간 절몰조릿대길 (국가숲길-산림청).gpx": "예전 파일",
    "한라산둘레길 9구간 (숫모르편백숲길).gpx": "예전 파일",
}

# GPX 진행 방향이 CSV(시작 → 종료)와 반대인 코스
REVERSE = {"olle-7-1", "olle-12", "olle-19", "dulle-1", "dulle-6"}

# 트랙(trkseg)이 여러 개이고 순서가 섞인 파일: (trkseg 번호, 뒤집기) 순서로 잇는다
SEGMENT_ORDER = {
    "dulle-4": [(1, True), (0, True), (2, True)],    # 법정사 → 시오름 → 돈내코
    "dulle-7": [(2, False), (1, False), (0, False)],  # 남조로 → 시험림길 삼거리 → 비자림로
}

# 이 좌표에서 가장 가까운 점까지만 쓴다.
TRIM_AT = {
    "olle-7": (33.2308, 126.5066),  # 두머니물. 이후는 공사로 막힌 원래 경로(강정·월평)
}

# 올레 7코스 우회 구간(두머니물 뒤에 이어 붙임). 파일이 없을 때 쓰는 메모
DETOUR_COURSE = "olle-7"
NOTES_NO_DETOUR = {
    "routeIncomplete": True,
    "missingSection": "두머니물 → 법환초등학교 → 제주월드컵경기장 → 서귀포버스터미널 (약 3km)",
}

# GPX가 옛 경로인 구간을 바꿔 끼울 좌표. 파일의 첫 점과 끝 점에 가장 가까운 GPX 점 사이를 바꾼다
SECTION_FILES = {
    "olle-1-1": Path("data/olle1-1_section.json"),  # 하고수동 → 비양도 입구 → 우도담수장 → 우도봉 아래
    "olle-21": Path("data/olle21_section.json"),    # 면수동 마을회관 → 별방밭길 → 별방진
    "olle-17": Path("data/olle17_section.json"),    # 관덕정 → 김만덕기념관 (종점)
}

# 올레 코스에서 GPX가 카카오맵 올레 표시와 어긋난 구간들 (코스별 목록, GPX 진행 순서). 만든 방법은 파일의 note
KAKAO_SECTIONS_FILE = Path("data/olle_kakao_sections.json")
# 코스를 하나씩 카카오맵과 겹쳐 보고 고른 수정 (시작·끝 바꾸기 포함). 위 파일을 반영한 뒤에 덧붙임. 형식은 파일의 note
REVIEW_FIXES_FILE = Path("data/olle_review_fixes.json")

# 변환 결과에 그대로 붙는 데이터 메모
NOTES: dict[str, dict] = {
    "olle-7": {
        "notice": "해안도로 공사로 서귀포버스터미널까지 임시 우회 중 (2028년 월평 방면 복구 예정). "
                  "두머니물 → 법환초 → 월드컵경기장 → 터미널 약 3km는 지도의 올레 표시를 보고 따라 그린 경로라 현장 표식과 조금 다를 수 있어요",
    },
}

# GPX 끝점이 실제 종점이 아닌 코스의 종점 좌표
END_COORD = {
    "olle-7": (33.2491, 126.5083),  # 서귀포버스터미널 (우회 경로가 없으면 경로는 두머니물에서 끝남)
}

# CSV 길이가 명백히 틀려 GPX 거리를 쓰는 코스
LENGTH_FROM_GPX = {"dulle-3"}  # CSV 0.2km

# GPX 거리(gpxKm)와 CSV 총길이가 10% 넘게 차이 나는 코스의 처리 기록 (2026-12-16 확인).
# 원칙: lengthKm(거리 필터·예상 시간)은 공공데이터 CSV 값을 쓰고, 지도 경로와 구간 자르기는 GPX를 쓴다.
# 이유를 적은 코스는 check_courses.py가 경고 대신 '기록됨'으로 센다.
# GPX 점 간격: 올레 GPX는 점 사이 중앙값 40~60m라 커브를 직선으로 잘라 실제보다 짧게 잡힌다 (둘레길은 30m 안팎).
SPARSE_GPX = "GPX 점 간격이 넓어(중앙값 약 50m) 커브가 직선으로 잘려 짧게 계산됨. 공공데이터 총길이 사용"
LENGTH_NOTES: dict[str, str] = {
    "olle-2": SPARSE_GPX,
    "olle-17": SPARSE_GPX + " (제주올레 안내 19.5km와 일치)",
    "olle-21": SPARSE_GPX,
    "olle-1-1": SPARSE_GPX + ". 하고수동~우도봉 아래는 바뀐 경로로 바꿔 끼움(data/olle1-1_section.json). "
                "우도 순환이라 출발 항구(천진항·하우목동항)에 따라 달라질 수 있음",
    "olle-10-1": "GPX가 더 김(섬 안 GPS 오차로 추정). 제주올레 안내 4.2km와 CSV가 일치해 공공데이터 총길이 사용",
    "olle-7": "GPX(두머니물까지) + 따라 그린 우회 구간(#8). GPX 점 간격이 넓어 짧게 계산됨. 공공데이터 총길이 사용",
    "olle-13": "GPX가 더 김. 카카오맵 올레 표시로 바꿔 끼운 뒤 17.6km로, 제주올레 안내 16.2km에 더 가깝고 CSV 14.8km는 옛 값으로 보임. 공공데이터 총길이 사용",
    "olle-18": "카카오맵 올레 표시대로 시작·끝과 중간 8곳을 바꿔 끼운 뒤 16.0km로 짧아짐. 공공데이터 총길이 사용",
    "dulle-3": "CSV 0.2km 오류라 GPX 거리 사용",
    "dulle-4": "GPX가 더 김. 다른 안내에는 13.5km도 있어 구간 기준 차이로 추정. 공공데이터 총길이 사용",
    "dulle-8": "GPX가 더 김. 짧은 구간이라 주차장 진입로 차이도 비율이 크게 잡힘. 공공데이터 총길이 사용",
}
LENGTH_WARN_RATIO = 0.10  # check_courses.py와 같은 기준

# ---------------------------------------------------------------------------
# 오르막 계산 (2026-12-16 정함, #5)
# GPS 고도는 평지에서도 몇 m씩 흔들려서, 점마다 오른 만큼을 그냥 더하면 바다길도 오르막이 크게 잡힌다.
#  1) 스무딩: 고도를 앞뒤 2점씩(5점) 중앙값으로 바꿔 튀는 점을 없앤다
#  2) 임계값: 마지막 기준점보다 5m 이상 오르면 그만큼 더하고, 5m 이상 내려가면 기준점을 낮춘다 (5m 미만 흔들림 무시)
# 이렇게 구한 값이 elevationGainM이고, 예상 시간의 오르막 보정(100m마다 +8분)에도 쓴다.
# 오르막 정도(tags.climb)는 코스 길이에 따라 달라지지 않게 km당 오르막(elevationGainM / gpxKm)으로 나눈다.
#   LOW  평탄  10m/km 미만  (평균 경사 1% 미만, 해안길 대부분)
#   MID  조금  10~25m/km   (오름·언덕이 한두 번)
#   HIGH 많음  25m/km 이상 (평균 경사 2.5% 이상, 오름을 넘거나 계속 오르는 숲길)
# 분포 (38개): LOW 13 · MID 19 · HIGH 6. 바다길은 HIGH 없음, 숲길 LOW는 절물조릿대길·3A코스·15-A코스
ELE_MEDIAN_WINDOW = 5
ELE_THRESHOLD_M = 5.0
CLIMB_LOW_MAX = 10.0   # m/km 미만이면 LOW
CLIMB_MID_MAX = 25.0   # m/km 미만이면 MID, 이상이면 HIGH

# 경로 지점별 값 (#17): route와 같은 길이의 배열
#   routeEle    스무딩한 고도(m, 정수). 구간을 자를 때 그 구간의 오르막을 계산
#   routeCoastM 해안선까지 거리(m, 정수, COAST_CAP_M에서 자름). 구간이 바다 가까이를 지나는 비율 계산
COAST_CAP_M = 3000
COAST_CELL_DEG = 0.02   # 해안선 선분을 이 크기 격자에 나눠 담아 가까운 것만 비교

GAP_KM = 1.0          # 이보다 먼 점 사이는 끊긴 것으로 본다
# 경로 근처 지점 이름과 화장실 (#78)
WAYPOINT_MATCH_M = 400.0   # 이름이 경유지와 맞는 장소를 찾는 범위
LANDMARK_M = 300.0         # 경유지가 아닌 장소를 지점 이름으로 쓰는 범위
TOILET_M = 150.0
LANDMARK_KINDS = {
    "natural": {"beach", "peak", "cape", "spring", "bay", "rock"},
    "place": {"village", "hamlet", "suburb", "neighbourhood", "locality", "square"},
    "tourism": {"attraction", "viewpoint", "museum"},
    "historic": {"monument", "castle", "archaeological_site", "memorial", "fort", "ruins", "beacon"},
    "leisure": {"park", "marina", "stadium", "nature_reserve"},
    "man_made": {"lighthouse", "pier"},
    "harbour": {"yes"},
    "landuse": {"harbour"},
    "amenity": {"townhall", "ferry_terminal"},
}
GENERIC_NAMES = {"전망대", "쉼터", "공원", "광장", "주차장", "정자", "놀이터", "어린이공원", "등대", "방파제", "표지석"}

THIN_M = 10.0         # route 출력 시 이보다 가까운 점은 생략 (통계는 전체 점으로 계산)


def haversine_km(a: tuple[float, float], b: tuple[float, float]) -> float:
    lat1, lng1 = map(math.radians, a)
    lat2, lng2 = map(math.radians, b)
    h = math.sin((lat2 - lat1) / 2) ** 2 + math.cos(lat1) * math.cos(lat2) * math.sin((lng2 - lng1) / 2) ** 2
    return 6371 * 2 * math.asin(math.sqrt(h))


def _xy(p: dict) -> tuple[float, float]:
    return p["lat"], p["lng"]


def course_id_from_name(name: str) -> str:
    """CSV 길명 → 코스 ID. 예: '제주 올레길 15코스 B' → 'olle-15b', '한라산둘레길 3구간 …' → 'dulle-3'."""
    m = re.match(r"제주 올레길 (\d+(?:-\d+)?)코스(?:\s*([AB]))?", name.strip())
    if m:
        return f"olle-{m.group(1)}{(m.group(2) or '').lower()}"
    m = re.match(r"한라산둘레길 (\d+)구간", name.strip())
    if m:
        return f"dulle-{m.group(1)}"
    raise ValueError(f"코스 ID를 만들 수 없는 길명: {name!r}")


def display_name(course_id: str, official: str) -> str:
    """'olle-15b' → '올레 15-B코스', 'dulle-7' + '한라산둘레길 7구간 사려니숲길' → '한라산둘레길 7구간 사려니숲길'."""
    if course_id.startswith("olle-"):
        m = re.fullmatch(r"olle-(\d+(?:-\d+)?)([ab]?)", course_id)
        suffix = f"-{m.group(2).upper()}" if m.group(2) else ""
        return f"올레 {m.group(1)}{suffix}코스"
    return re.sub(r"\(.*?\)", "", official).strip()


def walk_minutes(text: str | None) -> int:
    """'3~4시간' → 210, '3시간 30분' → 210, '4시간' → 240. 범위는 가운데 값."""
    if not text:
        return 0
    m = re.search(r"(\d+)\s*~\s*(\d+)\s*시간", text)
    if m:
        return (int(m.group(1)) + int(m.group(2))) * 30
    hours = re.search(r"(\d+)\s*시간", text)
    mins = re.search(r"(\d+)\s*분", text)
    return (int(hours.group(1)) * 60 if hours else 0) + (int(mins.group(1)) if mins else 0)


def split_waypoints(text: str | None) -> list[str]:
    return [w.strip() for w in (text or "").split("→") if w.strip()]


def read_gpx(path: Path, order: list[tuple[int, bool]] | None = None) -> list[dict]:
    root = ET.parse(path).getroot()
    segments = []
    for seg in root.iterfind(".//g:trkseg", GPX_NS):
        points = []
        for pt in seg.iterfind("g:trkpt", GPX_NS):
            ele = pt.find("g:ele", GPX_NS)
            value = float(ele.text) if ele is not None and ele.text else None
            points.append({
                "lat": float(pt.get("lat")),
                "lng": float(pt.get("lon")),
                "ele": value if value is not None and value >= 0 else None,  # -1 = 손으로 그린 점, 고도 없음
            })
        segments.append(points)
    if order:
        segments = [segments[i][::-1] if rev else segments[i] for i, rev in order]
    return [p for seg in segments for p in seg]


def trim_at(points: list[dict], target: tuple[float, float]) -> list[dict]:
    nearest = min(range(len(points)), key=lambda i: haversine_km(_xy(points[i]), target))
    return points[: nearest + 1]


def fix_route(course_id: str, points: list[dict]) -> list[dict]:
    if course_id in REVERSE:
        points = points[::-1]
    if course_id in TRIM_AT:
        points = trim_at(points, TRIM_AT[course_id])
    return points


def splice_section(points: list[dict], section: list[list[float]]) -> list[dict]:
    """section의 첫 점·끝 점에 가장 가까운 GPX 점 사이를 section으로 바꾼다. 바꾼 점에는 고도가 없음"""
    nearest = lambda lat, lng: min(range(len(points)), key=lambda i: haversine_km(_xy(points[i]), (lat, lng)))
    i, j = nearest(*section[0]), nearest(*section[-1])
    if i >= j:
        raise ValueError(f"바꿀 구간의 순서가 GPX와 반대: {i} >= {j}")
    return points[:i] + [{"lat": lat, "lng": lng, "ele": None} for lat, lng in section] + points[j + 1:]


def apply_review_fix(points: list[dict], fix: dict) -> list[dict]:
    """head로 시작을, sections로 중간을 (앞 구간 뒤에서만 찾음), tail로 끝을 바꾼다. 바꾼 점에는 고도가 없음"""
    as_points = lambda section: [{"lat": lat, "lng": lng, "ele": None} for lat, lng in section]
    nearest = lambda xy, start: min(range(start, len(points)), key=lambda i: haversine_km(_xy(points[i]), tuple(xy)))
    start = 0
    if "head" in fix:
        points = as_points(fix["head"]) + points[nearest(fix["head"][-1], 0) + 1:]
        start = len(fix["head"])
    for section in fix.get("sections", []):
        i = nearest(section[0], start)
        j = nearest(section[-1], i)
        points = points[:i] + as_points(section) + points[j + 1:]
        start = i + len(section)
    if "tail" in fix:
        points = points[:nearest(fix["tail"][0], start)] + as_points(fix["tail"])
    return points


def thin(points: list[dict], min_m: float = THIN_M) -> list[dict]:
    if len(points) < 3:
        return points
    kept = [points[0]]
    for p in points[1:-1]:
        if haversine_km(_xy(kept[-1]), _xy(p)) * 1000 >= min_m:
            kept.append(p)
    kept.append(points[-1])
    return kept


def smooth_elevations(points: list[dict], window: int = ELE_MEDIAN_WINDOW) -> list[float]:
    """고도가 있는 점만 모아 window개 중앙값으로 바꾼다 (손으로 그린 점의 고도 없음은 건너뜀)."""
    ele = [p["ele"] for p in points if p["ele"] is not None]
    half = window // 2
    return [statistics.median(ele[max(0, i - half): i + half + 1]) for i in range(len(ele))]


def elevation_gain(elevations: list[float], threshold: float = ELE_THRESHOLD_M) -> float:
    """threshold 이상 오른 만큼만 더한다. 그보다 작은 오르내림은 고도 오차로 본다."""
    if not elevations:
        return 0.0
    gain = 0.0
    ref = elevations[0]
    for e in elevations[1:]:
        if e - ref >= threshold:
            gain += e - ref
            ref = e
        elif ref - e >= threshold:
            ref = e
    return gain


def aligned_elevations(points: list[dict]) -> list[int | None]:
    """smooth_elevations를 모든 점에 맞춰 돌려준다. 고도 없는 점은 가장 가까운 앞뒤 값으로 채움."""
    smooth = iter(smooth_elevations(points))
    out: list[float | None] = [next(smooth) if p["ele"] is not None else None for p in points]
    known = [i for i, v in enumerate(out) if v is not None]
    if not known:
        return [None] * len(points)
    for i, v in enumerate(out):
        if v is None:
            j = min(known, key=lambda k: abs(k - i))
            out[i] = out[j]
    return [round(v) for v in out]


class Coastline:
    """해안선 선분과의 최단거리 (위경도를 지점 위도 기준 평면 m로 근사)."""

    def __init__(self, lines: list[list[list[float]]]):
        self.cells: dict[tuple[int, int], list[tuple[float, float, float, float]]] = {}
        for line in lines:
            for a, b in zip(line, line[1:]):
                seg = (a[0], a[1], b[0], b[1])
                for cell in {self._cell(a[0], a[1]), self._cell(b[0], b[1])}:
                    self.cells.setdefault(cell, []).append(seg)

    @staticmethod
    def _cell(lat: float, lng: float) -> tuple[int, int]:
        return int(lat // COAST_CELL_DEG), int(lng // COAST_CELL_DEG)

    def distance_m(self, lat: float, lng: float) -> int:
        ky = 111_320.0
        kx = ky * math.cos(math.radians(lat))
        cy, cx = self._cell(lat, lng)
        reach = int(COAST_CAP_M / (COAST_CELL_DEG * kx)) + 1
        best = float(COAST_CAP_M)
        for dy in range(-reach, reach + 1):
            for dx in range(-reach, reach + 1):
                for alat, alng, blat, blng in self.cells.get((cy + dy, cx + dx), ()):
                    ax, ay = (alng - lng) * kx, (alat - lat) * ky
                    bx, by = (blng - lng) * kx, (blat - lat) * ky
                    vx, vy = bx - ax, by - ay
                    L = vx * vx + vy * vy
                    t = 0.0 if L == 0 else max(0.0, min(1.0, -(ax * vx + ay * vy) / L))
                    best = min(best, math.hypot(ax + t * vx, ay + t * vy))
        return round(best)


def load_coastline(path: Path) -> Coastline | None:
    if not path.exists():
        return None
    return Coastline(json.loads(path.read_text(encoding="utf-8"))["lines"])


def _norm_name(text: str | None) -> str:
    return re.sub(r"[\s·.,()\-~]", "", text or "")


def _is_landmark(tags: dict) -> bool:
    return any(tags.get(k) in kinds for k, kinds in LANDMARK_KINDS.items())


class Places:
    """OSM 장소로 경로 근처 지점 이름과 화장실을 찾는다 (#78)."""

    def __init__(self, places: list[dict]):
        self.places = places

    def near(self, route: list[tuple[float, float]], max_m: float) -> list[tuple[float, dict]]:
        """경로에서 max_m 안에 있는 장소와 거리(m)"""
        lats, lngs = [p[0] for p in route], [p[1] for p in route]
        pad = max_m / 90_000.0
        out = []
        for p in self.places:
            if not (min(lats) - pad <= p["lat"] <= max(lats) + pad and min(lngs) - pad <= p["lng"] <= max(lngs) + pad):
                continue
            m = min(haversine_km((p["lat"], p["lng"]), q) for q in route) * 1000
            if m <= max_m:
                out.append((m, p))
        return out

    def landmarks(self, route, waypoints: list[str]) -> list[dict]:
        """경유지 이름과 맞는 장소는 경유지 이름으로, 나머지는 해변·포구·오름처럼 알아보기 쉬운 종류만"""
        named = [(m, p) for m, p in self.near(route, WAYPOINT_MATCH_M) if len(_norm_name(p["name"])) >= 2]
        out: list[dict] = []
        used: set[str] = set()
        for w in dict.fromkeys(waypoints):
            key = _norm_name(w)
            hits = [(len(_norm_name(p["name"])), m, p) for m, p in named if key and key in _norm_name(p["name"])]
            if not hits:
                continue
            _, _, p = min(hits, key=lambda h: h[:2])   # 이름이 가장 비슷한(짧은) 것, 그다음 가까운 것
            out.append({"name": w, "lat": p["lat"], "lng": p["lng"], "waypoint": True})
            used |= {key, _norm_name(p["name"])}
        for m, p in sorted(named, key=lambda x: x[0]):
            name = re.sub(r"\s*\(.*", "", p["name"]).strip()   # "큰엉 (Keuneong)" → "큰엉"
            key = _norm_name(name)
            if (m <= LANDMARK_M and _is_landmark(p["tags"]) and re.fullmatch(r"[가-힣0-9\s.·\-]{2,}", name)
                    and key not in used and key not in GENERIC_NAMES):
                used.add(key)
                out.append({"name": name, "lat": p["lat"], "lng": p["lng"], "waypoint": False})
        return out

    def toilets(self, route) -> list[list[float]]:
        return [[p["lat"], p["lng"]] for _, p in self.near(route, TOILET_M)
                if p["tags"].get("amenity") == "toilets" and p["tags"].get("access") not in ("private", "customers", "no")]


def climb_level(gain_m: float, km: float) -> str | None:
    if km <= 0:
        return None
    per_km = gain_m / km
    return "LOW" if per_km < CLIMB_LOW_MAX else "MID" if per_km < CLIMB_MID_MAX else "HIGH"


def route_stats(points: list[dict]) -> dict:
    dist = 0.0
    max_gap = 0.0
    for p, q in zip(points, points[1:]):
        step = haversine_km(_xy(p), _xy(q))
        dist += step
        max_gap = max(max_gap, step)
    gain = elevation_gain(smooth_elevations(points))
    stats = {"gpxKm": round(dist, 2), "elevationGainM": round(gain), "climb": climb_level(gain, dist)}
    if max_gap >= GAP_KM:
        stats["routeGapKm"] = round(max_gap, 2)
    return stats


def read_csv_rows(path: Path) -> list[dict]:
    for encoding in ("utf-8-sig", "cp949"):
        try:
            with path.open(encoding=encoding, newline="") as f:
                return list(csv.DictReader(f))
        except UnicodeDecodeError:
            continue
    raise UnicodeDecodeError("csv", b"", 0, 1, f"{path}: UTF-8도 CP949도 아님")


def load_tags(path: Path) -> dict[str, dict]:
    """course_tags.csv → {id: {type, region, coast, seasons, surface, carTraffic, carSections, lateAfternoonCaution, sights}}"""
    if not path.exists():
        return {}
    def as_list(v: str) -> list[str]:
        return [x.strip() for x in (v or "").split(";") if x.strip()]

    def as_sections(v: str) -> list[dict]:
        sections = []
        for item in as_list(v):
            m = re.fullmatch(r"(\d+(?:\.\d+)?)-(\d+(?:\.\d+)?)\s+(.+)", item)
            if not m:
                raise ValueError(f"carSections 형식 오류: {item!r} (예: 5.2-6.0 해맞이해안로)")
            sections.append({"fromKm": float(m.group(1)), "toKm": float(m.group(2)), "road": m.group(3)})
        return sections
    tags = {}
    with path.open(encoding="utf-8-sig") as f:
        for row in csv.DictReader(f):
            tags[row["id"]] = {
                "type": row["type"],
                "region": row["region"],
                "coast": row["coast"] or None,
                "seasons": as_list(row["seasons"]),
                "surface": row["surface"],
                "carTraffic": row["carTraffic"].strip().lower() == "true",
                "carSections": as_sections(row.get("carSections", "")),
                "lateAfternoonCaution": row["lateAfternoonCaution"].strip().lower() == "true",
                "sights": as_list(row["sights"]),
            }
    return tags


def to_float(value: str | None) -> float | None:
    try:
        return float(value) if value not in (None, "") else None
    except ValueError:
        return None


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--raw", default="data/raw")
    ap.add_argument("--tags", default="data/course_tags.csv")
    ap.add_argument("--out", default="data/courses.json")
    ap.add_argument("--intros", default="data/course_intros.json",
                    help="AI 소개글·경관 포인트 (#26). reviewed=true(사람이 검수한 것)만 넣는다")
    args = ap.parse_args()

    raw = Path(args.raw)
    gpx_dir = raw / "gpx"
    tags = load_tags(Path(args.tags))
    rows = read_csv_rows(raw / "jeju_trails.csv")
    coast = load_coastline(raw / "osm_coastline.json")
    detour_path = Path("data/olle7_detour.json")
    detour = json.loads(detour_path.read_text(encoding="utf-8"))["points"] if detour_path.exists() else None
    if detour is None:
        print("  ! 올레 7코스 우회 경로 없음 → 두머니물까지만 씁니다 (data/olle7_detour.json)", file=sys.stderr)
    places_path = raw / "osm_places.json"
    places = Places(json.loads(places_path.read_text(encoding="utf-8"))["places"]) if places_path.exists() else None
    if places is None:
        print("  ! OSM 장소 파일 없음 → landmarks·toilets 없이 만듭니다 (python data/scripts/fetch_places.py)", file=sys.stderr)
    intros_path = Path(args.intros)
    intros = json.loads(intros_path.read_text(encoding="utf-8")).get("courses", {}) if intros_path.exists() else {}
    unreviewed = sorted(cid for cid, v in intros.items() if not v.get("reviewed"))
    if unreviewed:
        print(f"  ! 검수 전 소개글 {len(unreviewed)}개는 넣지 않음 ({args.intros}에서 reviewed를 true로)", file=sys.stderr)
    if coast is None:
        print("  ! 해안선 파일 없음 → routeCoastM 없이 만듭니다 (python data/scripts/fetch_coastline.py)", file=sys.stderr)
    kakao_sections = json.loads(KAKAO_SECTIONS_FILE.read_text(encoding="utf-8"))["courses"]
    review_fixes = json.loads(REVIEW_FIXES_FILE.read_text(encoding="utf-8"))["courses"]
    courses = []
    problems = []
    if not tags:
        problems.append(f"태그 파일 없음 → {args.tags}")

    for row in rows:
        src = {COLUMN_MAP[k]: v for k, v in row.items() if k in COLUMN_MAP}
        course_id = course_id_from_name(src["name"])

        gpx_name = COURSE_GPX.get(course_id)
        gpx_path = gpx_dir / gpx_name if gpx_name else None
        points: list[dict] = []
        if gpx_path is None:
            problems.append(f"{course_id}: 대응 GPX 없음")
        elif not gpx_path.exists():
            problems.append(f"{course_id}: 파일 없음 → {gpx_path}")
        else:
            points = fix_route(course_id, read_gpx(gpx_path, SEGMENT_ORDER.get(course_id)))
            if course_id == DETOUR_COURSE and detour:
                points += [{"lat": lat, "lng": lng, "ele": None} for lat, lng in detour]
            if course_id in SECTION_FILES:
                points = splice_section(points, json.loads(SECTION_FILES[course_id].read_text(encoding="utf-8"))["points"])
            for section in kakao_sections.get(course_id, []):
                points = splice_section(points, section)
            if course_id in review_fixes:
                points = apply_review_fix(points, review_fixes[course_id])
            for p, e in zip(points, aligned_elevations(points)):
                p["sele"] = e
        stats = route_stats(points) if points else {}
        if "routeGapKm" in stats:
            problems.append(f"{course_id}: 경로 중간에 {stats['routeGapKm']}km 끊김")

        tag = tags.get(course_id)
        if tag is None:
            problems.append(f"{course_id}: 태그 없음")
            tag = {"type": None, "region": None, "coast": None, "seasons": [], "surface": None,
                   "carTraffic": False, "carSections": [], "lateAfternoonCaution": False, "sights": []}

        length = to_float(src.get("lengthKm"))
        if course_id in LENGTH_FROM_GPX and stats:
            length = stats["gpxKm"]

        def place(name: str, idx: int) -> dict | None:
            if not points:
                return None
            lat, lng = (END_COORD[course_id] if idx == -1 and course_id in END_COORD
                        else _xy(points[idx]))
            return {"name": (name or "").strip(), "lat": round(lat, 6), "lng": round(lng, 6)}

        item = {
            "id": course_id,
            "name": display_name(course_id, src["name"]),
            "officialName": src["name"],
            "category": "OLLE" if course_id.startswith("olle-") else "DULLE",
            "type": tag["type"],
            "region": tag["region"],
            "lengthKm": length,
            "walkMinutes": walk_minutes(src.get("walkTime")),
            "start": place(src.get("startName"), 0),
            "end": place(src.get("endName"), -1),
            "waypoints": split_waypoints(src.get("waypoints")),
            "description": (src.get("description") or "").strip(),
            "tags": {
                "climb": stats.get("climb"),
                "coast": tag["coast"],
                "seasons": tag["seasons"],
                "surface": tag["surface"],
                "carTraffic": tag["carTraffic"],
                "carSections": tag["carSections"],
                "lateAfternoonCaution": tag["lateAfternoonCaution"],
                "sights": tag["sights"],
            },
            "gpxKm": stats.get("gpxKm"),
            "elevationGainM": stats.get("elevationGainM"),
            "gpx": gpx_name,
            "route": [[round(p["lat"], 6), round(p["lng"], 6)] for p in thin(points)],
        }
        if points and all(p["sele"] is not None for p in points):
            item["routeEle"] = [p["sele"] for p in thin(points)]
        if points and coast:
            item["routeCoastM"] = [coast.distance_m(p["lat"], p["lng"]) for p in thin(points)]
        if points and places:
            path = [_xy(p) for p in thin(points)]
            item["landmarks"] = places.landmarks(path, item["waypoints"])
            item["toilets"] = places.toilets(path)
        intro = intros.get(course_id)
        if intro and intro.get("reviewed"):
            item["intro"] = intro["intro"]
            if intro.get("scenicPoints"):
                item["scenicPoints"] = intro["scenicPoints"]
        item.update(NOTES.get(course_id, {}))
        if course_id == DETOUR_COURSE and not detour:
            item.update(NOTES_NO_DETOUR)
        if course_id in LENGTH_NOTES:
            item["lengthNote"] = LENGTH_NOTES[course_id]
        elif length and stats and abs(stats["gpxKm"] - length) / length > LENGTH_WARN_RATIO:
            problems.append(f"{course_id}: GPX {stats['gpxKm']}km, CSV {length}km 차이 10% 초과인데 LENGTH_NOTES에 처리 기록 없음")
        item["dataCheckedAt"] = DATA_CHECKED_AT
        item["sourceUrl"] = SOURCE_URL
        courses.append(item)

    # 거리를 GPX로 바꾼 코스는 소요시간도 같은 분류의 km당 소요시간 중앙값으로 다시 잡는다 (10분 단위)
    for c in courses:
        if c["id"] not in LENGTH_FROM_GPX or not c["lengthKm"]:
            continue
        paces = [o["walkMinutes"] / o["lengthKm"] for o in courses
                 if o["category"] == c["category"] and o["id"] not in LENGTH_FROM_GPX
                 and o["walkMinutes"] and o["lengthKm"]]
        if paces:
            c["walkMinutes"] = int(round(c["lengthKm"] * statistics.median(paces) / 10) * 10)

    # 대응 점검: CSV에 없는 ID, 폴더에 있지만 어디에도 쓰지 않는 파일
    csv_ids = {c["id"] for c in courses}
    for course_id in sorted(set(COURSE_GPX) - csv_ids):
        problems.append(f"{course_id}: COURSE_GPX에 있지만 CSV에 없음")
    for course_id in sorted(set(tags) - csv_ids):
        problems.append(f"{course_id}: 태그 파일에 있지만 CSV에 없음")
    if gpx_dir.exists():
        known = set(COURSE_GPX.values()) | set(EXCLUDED_GPX)
        for path in sorted(gpx_dir.glob("*.gpx")):
            if path.name not in known:
                problems.append(f"쓰지 않는 GPX: {path.name}")

    Path(args.out).write_text(json.dumps({"courses": courses}, ensure_ascii=False, indent=2), encoding="utf-8")
    print(f"{len(courses)} courses → {args.out}")
    for p in problems:
        print(f"  ! {p}", file=sys.stderr)


if __name__ == "__main__":
    main()
