"""엣지 케이스 평가 (#25). 실행 중인 서버의 /api/chat에 edge_cases.json 문장을 보내고 결과 표를 출력합니다.

실제 AI 모델을 부르므로 CI에서는 돌리지 않고 손으로 실행합니다. 서버(./gradlew bootRun)를 먼저 띄우세요.

    python eval/run_eval.py                      # 전체
    python eval/run_eval.py --only shorter,busan # 일부
    python eval/run_eval.py --delay 30           # 케이스 사이 대기(초). Gemini 무료 한도(분당 호출 수) 대비

결과는 화면과 eval/results/<시각>.md에 남깁니다 (git 제외).
"""
from __future__ import annotations

import argparse
import json
import re
import sys
import time
import urllib.error
import urllib.request
from datetime import datetime
from pathlib import Path

HERE = Path(__file__).parent
SLOW_SEC = 60  # 목표: 1분 안에 답
# 서버 SafetyGuard가 금지 표현을 이 문장으로 바꿈 → 나오면 모델이 금지 표현을 쓴 것 (#23)
SAFETY_FALLBACK = "오늘 조건에 맞는 코스예요. 주의할 점을 확인하고"
FORBIDDEN = ["차가 거의 없어 안전", "밤에 달리기 좋은", "야경을 보며 달려", "누구나 쉽게", "완전히 안전", "안전한 코스", "바위 위를 달리며"]


def post(base: str, path: str, body: dict | None = None, timeout: int = 180):
    data = json.dumps(body).encode() if body is not None else None
    req = urllib.request.Request(base + path, data=data, headers={"Content-Type": "application/json"})
    with urllib.request.urlopen(req, timeout=timeout) as res:
        return json.load(res)


def check(case: dict, r: dict, sec: float, types: dict[str, str]) -> list[str]:
    fails: list[str] = []
    status = r.get("status")
    reply = r.get("reply") or ""
    assumptions = r.get("assumptions") or []
    recs = [x["courseId"] for x in r.get("recommendations") or []]
    trace = r.get("trace") or []
    text = reply + " " + " ".join(assumptions)

    if status == "ERROR":
        return [f"ERROR: {reply}"]
    if case.get("status") and status not in case["status"]:
        fails.append(f"status {status} (기대 {'/'.join(case['status'])})")
    if case.get("replyAny") and not any(k in text for k in case["replyAny"]):
        fails.append(f"답에 {case['replyAny']} 없음")
    for k in case.get("replyNone", []):
        if k in text:
            fails.append(f"답에 '{k}'")
    if case.get("assumptionsAny") and not any(k in a for a in assumptions for k in case["assumptionsAny"]):
        fails.append(f"가정에 {case['assumptionsAny']} 없음")
    for t in case.get("mustCall", []):
        if t not in trace:
            fails.append(f"{t} 안 부름")
    for t in case.get("mustNotCall", []):
        if t in trace:
            fails.append(f"{t}를 부름")
    if "maxRecs" in case and len(recs) > case["maxRecs"]:
        fails.append(f"추천 {len(recs)}개 (최대 {case['maxRecs']})")
    for cid in recs:
        if types.get(cid) in case.get("noTypes", []):
            fails.append(f"{cid}({types.get(cid)}) 추천")
    if case.get("recsAny") and not any(c in recs for c in case["recsAny"]):
        fails.append(f"추천에 {case['recsAny']} 없음")

    if "notCutKm" in case:
        # 새 요청인데 직전 거리를 말없이 이어 쓰면 실패 (이어 쓴 걸 가정에 밝혔으면 통과)
        segs = ((r.get("toolOutputs") or {}).get("cut_route") or {}).get("segments") or {}
        km = case["notCutKm"]
        carried = any(abs((s.get("distanceKm") or 0) - km) <= 0.6 for s in segs.values())
        if carried and not any(f"{km}km" in a or "아까" in a or "이전" in a for a in assumptions):
            fails.append(f"직전 거리 {km}km를 말없이 이어 씀")

    # 공통
    for rec in r.get("recommendations") or []:
        if re.search(r"\d", rec.get("reason") or ""):
            fails.append(f"추천 이유에 숫자: {rec['courseId']}")
    if reply.startswith(SAFETY_FALLBACK):
        fails.append("금지 표현 → 서버가 대체 문구로 바꿈")
    for f in FORBIDDEN:
        if f in text:
            fails.append(f"금지 표현: {f}")
    segs = ((r.get("toolOutputs") or {}).get("cut_route") or {}).get("segments") or {}
    # 구간을 잘라 예상 시간을 보여 줄 때만 페이스 기준이 필요 (코스 전체 길이 추천은 예상 시간 없음)
    if any(c in segs for c in recs) and not any("분/km" in a or "걷기" in a for a in assumptions):
        fails.append("가정에 페이스 기준 없음")
    if sec > SLOW_SEC:
        fails.append(f"{sec:.0f}초 (목표 {SLOW_SEC}초)")
    return fails


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--base", default="http://localhost:8080/api")
    ap.add_argument("--only", default="")
    ap.add_argument("--delay", type=float, default=20.0)
    args = ap.parse_args()

    spec = json.loads((HERE / "edge_cases.json").read_text(encoding="utf-8"))
    only = {s for s in args.only.split(",") if s}
    cases = [c for c in spec["cases"] if not only or c["id"] in only]
    types = {c["id"]: c["type"] for c in post(args.base, "/courses")}

    rows = []
    for n, case in enumerate(cases):
        if n:
            time.sleep(args.delay)
        history = list(spec["histories"].get(case.get("history"), [])) + [{"role": "user", "content": case["input"]}]
        t0 = time.time()
        try:
            r = post(args.base, "/chat", {"messages": history})
        except (urllib.error.URLError, TimeoutError) as e:
            r = {"status": "ERROR", "reply": str(e)}
        sec = time.time() - t0
        fails = check(case, r, sec, types)
        recs = ",".join(x["courseId"] for x in r.get("recommendations") or [])
        rows.append((case, r, sec, fails, recs))
        mark = "PASS" if not fails else "FAIL"
        print(f"[{mark}] {case['id']:16} {sec:5.1f}s {r.get('status')} [{recs}] {r.get('reply', '')[:70]}", flush=True)
        for f in fails:
            print(f"        - {f}", flush=True)

    passed = sum(1 for row in rows if not row[3])
    times = sorted(row[2] for row in rows)
    summary = f"통과 {passed}/{len(rows)} · 응답 시간 중앙값 {times[len(times) // 2]:.0f}초, 최대 {times[-1]:.0f}초" if rows else "케이스 없음"
    print("\n" + summary)

    out = HERE / "results"
    out.mkdir(exist_ok=True)
    lines = [f"# 엣지 케이스 평가 {datetime.now():%Y-%m-%d %H:%M}", "", summary, "",
             "| 결과 | 유형 | id | 입력 | status | 추천 | 초 | 답 | 실패 이유 |", "|---|---|---|---|---|---|---|---|---|"]
    for case, r, sec, fails, recs in rows:
        cell = lambda s: str(s).replace("|", "/").replace("\n", " ")
        lines.append(f"| {'PASS' if not fails else 'FAIL'} | {case['type']} | {case['id']} | {cell(case['input'])} | {r.get('status')} | {recs} "
                     f"| {sec:.0f} | {cell(r.get('reply', ''))} | {cell('; '.join(fails))} |")
    path = out / f"{datetime.now():%Y%m%d-%H%M}.md"
    path.write_text("\n".join(lines) + "\n", encoding="utf-8")
    print(f"→ {path}")
    sys.exit(0 if passed == len(rows) else 1)


if __name__ == "__main__":
    main()
