# 에이전트 평가 (#25)

기획서 "엣지 케이스와 대응" 표를 평가 문장으로 옮긴 세트입니다. 실제 AI 모델을 부르므로 CI에서는 돌리지 않습니다.

```bash
cd backend && ./gradlew bootRun                 # 서버 먼저
python eval/run_eval.py                          # 전체 (케이스 사이 20초 대기)
python eval/run_eval.py --only shorter,busan     # 일부
python eval/run_eval.py --delay 30               # Gemini 무료 한도(분당 호출 수)에 걸리면 늘림
```

- `edge_cases.json`: 케이스와 기대 동작 (status, 들어가야 할 말, 불러야 하는/부르면 안 되는 도구, 추천하면 안 되는 코스 유형 등)
- 공통 검사: 추천 이유에 숫자 없음, 금지 표현 없음, 구간을 자른 추천이면 가정에 페이스 기준, 60초 안에 답
- 결과는 화면과 `eval/results/<시각>.md`에 남습니다 (git 제외)
- 결과와 고친 내용은 `docs/개선기록.md`에 정리합니다
