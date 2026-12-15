# 원본 데이터 (git 제외)

여기에 아래 원본을 넣고 `python data/scripts/build_courses.py`를 실행합니다.

- `jeju_trails.csv` — 제주특별자치도_길관광정보 (전국길관광정보표준데이터, 기준일 2026-10-14)
- `gpx/*.gpx` — 코스별 GPX 38개. 내려받은 파일 이름 그대로 넣습니다. 어떤 파일이 어떤 코스인지는 `build_courses.py`의 `COURSE_GPX`에 있고, 중복·예전 파일은 `EXCLUDED_GPX`에 있습니다.
태그(유형, 지역, 해안 방향, 계절, 노면, 차량 통행, 시간대 주의, 볼거리)는 직접 만든 데이터라 git에 포함되는 `data/course_tags.csv`에 있습니다.
