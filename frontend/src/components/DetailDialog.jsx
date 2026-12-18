import { useState } from "react";
import { AlertTriangle, Check, MapPin, PackageCheck, Play, Share2, Star, X } from "lucide-react";
import { cautionsOf } from "../lib/cautions.js";
import { linkQuery } from "../lib/saved.js";
import Modal from "./Modal.jsx";
import { Button } from "./ui/button.jsx";

/** 코스 상세: 경유지, 소개글 자리, 항상 보이는 주의할 점, 공유·스테이션·기어 드롭 버튼 */
export default function DetailDialog({ open, selected, walking, favorite, onFavorite, onRun, onStation, onGearDrop, onClose }) {
  const course = selected?.course;
  const segment = selected?.segment;
  const cautions = course ? cautionsOf(course, selected.segment) : [];

  const link = course ? `${location.origin}/?${linkQuery(selected)}` : "";
  const [shared, setShared] = useState(null); // { link, copied }

  /** 보고 있는 코스와 구간을 여는 링크 복사 (#32). 복사가 막힌 브라우저면 링크를 보여 줌 */
  async function share() {
    try {
      await navigator.clipboard.writeText(link);
      setShared({ link, copied: true });
    } catch {
      setShared({ link, copied: false });
    }
  }

  return (
    <Modal label="코스 상세" open={open && Boolean(course)} onClose={onClose}>
      {course && (
        <div className="flex flex-col gap-4">
          <div>
            <div className="flex items-start justify-between gap-3">
              <h2 className="m-0 text-xl font-bold tracking-tight text-foreground">{course.name}</h2>
              <Button type="button" variant="ghost" size="icon" aria-label="닫기" onClick={onClose} className="-mt-1.5 -mr-2 shrink-0">
                <X className="w-5 h-5" />
              </Button>
            </div>
            {/* 자른 구간이면 코스 전체 대신 그 구간과 지나는 경유지 (#78) */}
            <div className="mt-1.5 text-sm text-muted-foreground leading-relaxed">
              {segment ? (
                <>
                  {segment.label && <p className="m-0 font-medium text-foreground/90">{segment.label}</p>}
                  {segment.waypoints && <p className="m-0 mt-0.5">지나는 곳: {segment.waypoints.join(" → ")}</p>}
                  {!segment.label && !segment.waypoints && <p className="m-0">코스 일부 구간이에요. 위치는 지도에서 확인해 주세요.</p>}
                </>
              ) : (
                <p className="m-0">{course.waypoints?.join(" → ")}</p>
              )}
            </div>
          </div>

          {/* AI가 미리 쓰고 사람이 검수한 소개글·경관 포인트 (#26). 숫자·주의할 점은 아래 데이터 칸에서 */}
          {course.intro && <p className="m-0 text-sm leading-relaxed text-foreground/90">{course.intro}</p>}

          {course.scenicPoints?.length > 0 && (
            <ul className="m-0 pl-5 space-y-1.5 text-[13px] leading-relaxed text-foreground/90 list-disc marker:text-sea">
              {course.scenicPoints.map((p) => (
                <li key={p.name}>
                  <strong className="text-sea font-semibold">{p.name}</strong> {p.note}
                </li>
              ))}
            </ul>
          )}

          <div className="rounded-xl border border-warn/25 bg-warn-light/70 p-3 text-[13px] text-warn space-y-1">
            <div className="flex items-start gap-1.5">
              <AlertTriangle className="w-4 h-4 shrink-0 mt-0.5" aria-hidden="true" />
              <div>
                <strong>주의할 점</strong> {cautions.join(" · ") || "없음"}
              </div>
            </div>
            {course.tags?.carSections?.length > 0 && (
              <p className="m-0 pl-5.5">
                차량 통행 구간:{" "}
                {course.tags.carSections.map((s) => `${s.fromKm}~${s.toKm}km ${s.road}`).join(", ")}
              </p>
            )}
            {course.notice && <p className="m-0 pl-5.5">{course.notice}</p>}
            {course.missingSection && <p className="m-0 pl-5.5">지도에 없는 구간: {course.missingSection}</p>}
          </div>

          {course.dataCheckedAt && (
            <p className="m-0 text-xs text-muted-foreground">
              데이터 확인 {course.dataCheckedAt}
              {" · 지명·도로 © OpenStreetMap"}
              {course.sourceUrl && (
                <>
                  {" · "}
                  <a href={course.sourceUrl} target="_blank" rel="noreferrer" className="text-sea underline underline-offset-2">
                    출처
                  </a>
                </>
              )}
            </p>
          )}
        </div>
      )}

      {shared && shared.link === link && (
        <p className="mt-3 mb-0 rounded-lg bg-sea-light px-3 py-2 text-xs text-sea break-all" role="status">
          {shared.copied ? (
            <span className="inline-flex items-center gap-1 font-medium">
              <Check className="w-3.5 h-3.5" /> 링크를 복사했어요.
            </span>
          ) : (
            <>이 링크를 복사해 주세요: {link}</>
          )}
        </p>
      )}

      {walking && (
        <p className="mt-3 mb-0 text-xs text-muted-foreground">
          걷기에는 장비 대여를 안내하지 않아요. 카드 목록에서 페이스를 바꾸면 신청할 수 있어요.
        </p>
      )}

      <div className="sticky -bottom-6 -mx-6 -mb-6 px-6 pt-3 pb-5 mt-5 bg-card border-t border-border/70 flex flex-wrap justify-end gap-2">
        <Button type="button" onClick={onRun}>
          <Play className="w-4 h-4" />
          이 코스로 달리기
        </Button>
        <Button type="button" variant="outline" onClick={share}>
          <Share2 className="w-4 h-4" />
          공유
        </Button>
        <Button type="button" variant="outline" aria-pressed={favorite} onClick={onFavorite}>
          <Star className={`w-4 h-4 ${favorite ? "fill-amber-400 text-amber-500" : ""}`} />
          {favorite ? "즐겨찾기 해제" : "즐겨찾기"}
        </Button>
        {selected?.near && (
          <Button type="button" variant="outline" onClick={onStation}>
            <MapPin className="w-4 h-4" />
            스테이션 이용 안내
          </Button>
        )}
        {/* 걷기 기준이면 러닝 장비 대여는 안내하지 않음 (#38) */}
        {!walking && (
          <Button type="button" variant="outline" onClick={onGearDrop}>
            <PackageCheck className="w-4 h-4" />
            기어 드롭 신청
          </Button>
        )}
      </div>
    </Modal>
  );
}
