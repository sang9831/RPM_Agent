import { AlertTriangle, ChevronRight, MapPin, Sparkles } from "lucide-react";
import { cautionsOf } from "../lib/cautions.js";
import { climbLabel } from "../lib/labels.js";
import { formatPace, isWalk } from "../lib/pace.js";
import { planOf } from "../lib/route.js";
import { cn } from "../lib/utils.js";
import { Card } from "./ui/card.jsx";

/** 점수순 추천 카드 1~3개. 특보면 카드 대신 안내만 */
export default function CourseCards({ warning, warningType, picks, pace, sunset, onSelect }) {
  if (warning) {
    return (
      <Card className="border-warn/30 bg-warn-light/70 p-4 text-sm text-warn flex items-start gap-2.5">
        <AlertTriangle className="w-4 h-4 shrink-0 mt-0.5" aria-hidden="true" />
        <span>
          {warningType ? `기상특보(${warningType})가 발효 중이에요. ` : ""}특보가 풀릴 때까지 러닝은 쉬어 가는 걸 권해요.
        </span>
      </Card>
    );
  }
  if (picks.length === 0) return null;

  const mode = isWalk(pace) ? "걷기" : "러닝";
  return (
    <div className="flex flex-col gap-3">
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
                  {km}km{shape && ` ${shape}`} · {mode} 약 {est.min}~{est.max}분 (km당 {formatPace(pace)}분 기준) · 오르막 {climbLabel(course.tags?.climb)}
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
                <RpmLink near={near} />
              </div>
            </Card>
          );
        })}
      </div>
    </div>
  );
}

/** RPM 연계 한 줄: 경로가 스테이션 근처면 스테이션, 아니면 기어 드롭 신청 가능 (장소는 신청 창에서 정함) */
function RpmLink({ near }) {
  if (near) {
    const where = near.km < 0.1 ? "경로 바로 옆" : `경로에서 ${near.km.toFixed(1)}km`;
    return (
      <div className="inline-flex items-center gap-1 text-xs font-semibold text-sea">
        <MapPin className="w-3.5 h-3.5 shrink-0" aria-hidden="true" />
        <span>{near.station.name} · {where}</span>
      </div>
    );
  }
  return (
    <div className="inline-flex items-center gap-1 text-xs font-medium text-sea">
      <Sparkles className="w-3.5 h-3.5 shrink-0" aria-hidden="true" />
      <span>기어 드롭 신청 가능</span>
    </div>
  );
}
