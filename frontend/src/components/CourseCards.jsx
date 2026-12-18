import { useEffect, useState } from "react";
import { AlertTriangle, ChevronRight, MapPin, Sparkles } from "lucide-react";
import { cautionsOf } from "../lib/cautions.js";
import { climbLabel } from "../lib/labels.js";
import { PACES, formatPace, isWalk } from "../lib/pace.js";
import { planOf } from "../lib/route.js";
import { cn } from "../lib/utils.js";
import { Badge } from "./ui/badge.jsx";
import { Card } from "./ui/card.jsx";

/** 점수순 추천 카드 1~3개. 특보면 카드 대신 안내만 */
export default function CourseCards({ warning, warningType, picks, pace, sunset, onPace, onSelect }) {
  if (warning) {
    return (
      <Card className="border-warn/30 bg-warn-light/70 p-4 text-sm text-warn flex items-start gap-2.5">
        <AlertTriangle className="w-4 h-4 shrink-0 mt-0.5" aria-hidden="true" />
        <span>
          {warningType ? `기상특보(${warningType})가 발효 중이에요. ` : ""}오늘은 러닝을 쉬어 가는 걸 권해요.
        </span>
      </Card>
    );
  }
  if (picks.length === 0) return null;

  const mode = isWalk(pace) ? "걷기" : "러닝";
  return (
    <div className="flex flex-col gap-3">
      <PaceBar pace={pace} onPace={onPace} />
      <div className="grid grid-cols-[repeat(auto-fit,minmax(260px,1fr))] gap-3">
        {picks.map((pick, idx) => {
          const { rec, course, segment, near } = pick;
          const { km, shape, est, start } = planOf(pick, pace, sunset);
          const isForest = course.type === "FOREST";
          const cautions = cautionsOf(course, segment);

          return (
            <Card
              key={course.id}
              role="button"
              tabIndex={0}
              onClick={() => onSelect(pick)}
              onKeyDown={(e) => {
                if (e.key === "Enter" || e.key === " ") {
                  e.preventDefault();
                  onSelect(pick);
                }
              }}
              className={cn(
                "group relative flex flex-col justify-between p-4 border-l-4 cursor-pointer transition-all hover:-translate-y-0.5 hover:shadow-md focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-sea focus-visible:ring-offset-2",
                isForest ? "border-l-forest" : "border-l-sea",
              )}
            >
              <div>
                <div className="flex items-start justify-between gap-2">
                  <div className="flex items-center gap-2 min-w-0">
                    {picks.length > 1 && (
                      <span
                        className={cn(
                          "inline-grid place-items-center w-5 h-5 rounded-full text-[11px] font-bold text-white shrink-0",
                          isForest ? "bg-forest" : "bg-sea",
                        )}
                      >
                        {idx + 1}
                      </span>
                    )}
                    <h3 className="m-0 text-base font-bold text-foreground truncate">{course.name}</h3>
                  </div>
                  <ChevronRight className="w-4 h-4 text-muted-foreground/60 shrink-0 mt-0.5 transition-transform group-hover:translate-x-0.5 group-hover:text-sea" />
                </div>

                <div className="mt-1.5 text-xs font-medium text-muted-foreground">
                  {km}km{shape && ` ${shape}`} · {mode} 약 {est.min}~{est.max}분 · 오르막 {climbLabel(course.tags?.climb)}
                  {start ? ` · ${start} 전 출발` : ""}
                </div>

                {segment?.label && (
                  <div className="mt-1 text-xs text-muted-foreground">{segment.label}</div>
                )}

                <p className="mt-2.5 mb-2 text-sm leading-relaxed text-foreground/90">{rec.reason}</p>
              </div>

              <div className="pt-2 border-t border-border/60 flex flex-col gap-1.5">
                {cautions.length > 0 && (
                  <div className="text-xs font-medium text-warn leading-snug">
                    {cautions.join(" · ")}
                  </div>
                )}
                <RpmLink course={course} segment={segment} near={near} shape={shape} walking={isWalk(pace)} />
              </div>
            </Card>
          );
        })}
      </div>
    </div>
  );
}

/** RPM 연계 한 줄: 경로가 스테이션 근처면 스테이션, 아니면 기어 드롭 받을 곳·돌려줄 곳 */
function RpmLink({ course, segment, near, shape, walking }) {
  if (near) {
    const where = near.km < 0.1 ? "경로 바로 옆" : `경로에서 ${near.km.toFixed(1)}km`;
    return (
      <div className="inline-flex items-center gap-1 text-xs font-semibold text-sea">
        <MapPin className="w-3.5 h-3.5 shrink-0" aria-hidden="true" />
        <span>{near.station.name} · {where}</span>
      </div>
    );
  }
  if (walking) return null; // 걷기 기준이면 장비 대여는 안내하지 않음 (#38)
  // 자른 구간은 근처에 이름 있는 곳이 없으면 이름이 없음 (#78)
  const start = segment ? segment.startName || "구간 출발점" : course.start.name;
  const end = segment ? segment.endName || "구간 도착점" : course.end.name;
  return (
    <div className="inline-flex items-center gap-1 text-xs font-medium text-sea">
      <Sparkles className="w-3.5 h-3.5 shrink-0" aria-hidden="true" />
      <span>
        기어 드롭(준비 중) · {shape === "편도" ? `전달 ${start} → 회수 ${end}` : `전달·회수 ${start}`}
      </span>
    </div>
  );
}

/** 5km 기록(분) → 페이스(분/km), 소수 한 자리 */
const toPace = (fiveKmMinutes) => Math.round((Number(fiveKmMinutes) / 5) * 10) / 10;

/** 페이스 버튼 3개와 "5km 몇 분?" 입력칸 */
function PaceBar({ pace, onPace }) {
  const [fiveKm, setFiveKm] = useState("");
  const preset = PACES.some((p) => p.value === pace);

  // 버튼이나 채팅으로 페이스가 바뀌면 입력해 둔 기록은 지움
  useEffect(() => {
    if (fiveKm && toPace(fiveKm) !== pace) setFiveKm("");
  }, [pace]); // eslint-disable-line react-hooks/exhaustive-deps

  function changeFiveKm(e) {
    setFiveKm(e.target.value);
    const minutes = Number(e.target.value);
    if (minutes >= 15 && minutes <= 150) onPace(toPace(minutes));
  }

  return (
    <div className="flex flex-wrap items-center gap-1.5 text-xs sm:text-[13px]">
      {PACES.map((p) => {
        const active = p.value === pace;
        return (
          <button
            key={p.value}
            type="button"
            aria-pressed={active}
            onClick={() => onPace(p.value)}
            className={cn(
              "inline-flex items-center gap-1 px-3 py-1.5 rounded-full border transition-colors cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring",
              active
                ? "border-sea bg-sea text-white font-semibold shadow-2xs"
                : "border-border bg-card text-foreground hover:border-sea/50 hover:bg-sea-light/40",
            )}
          >
            <span>{p.label}</span>
            <small className={cn("text-[11px]", active ? "text-white/80" : "text-muted-foreground")}>
              {formatPace(p.value)}분/km
            </small>
          </button>
        );
      })}
      <label className="inline-flex items-center gap-1.5 text-muted-foreground ml-0.5">
        <span>5km</span>
        <input
          type="number"
          min="15"
          max="150"
          inputMode="numeric"
          value={fiveKm}
          onChange={changeFiveKm}
          placeholder="몇"
          className="ios-input-safe w-14 h-8 px-2 border border-border rounded-lg bg-card text-center text-xs text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
        />
        <span>분?</span>
      </label>
      {(isWalk(pace) || !preset) && (
        <Badge variant="sea" className="font-medium">
          {isWalk(pace) ? "걷기 기준이에요" : `페이스 ${formatPace(pace)}분/km 기준이에요`}
        </Badge>
      )}
    </div>
  );
}
