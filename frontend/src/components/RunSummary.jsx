import { useEffect, useRef } from "react";
import { ArrowLeft, MapPin, Navigation, PackageCheck } from "lucide-react";
import { cautionsOf } from "../lib/cautions.js";
import { isWalk } from "../lib/pace.js";
import { planOf } from "../lib/route.js";
import { Button, buttonVariants } from "./ui/button.jsx";
import { Card } from "./ui/card.jsx";

/** "이 코스로 달리기"를 누른 뒤의 출발 요약 (#37). 지도에는 이 구간만 남음 */
export default function RunSummary({ pick, pace, sunset, onStation, onGearDrop, onBack }) {
  const { course, segment, route, near } = pick;
  const { km, shape, est, start } = planOf(pick, pace, sunset);
  const mode = isWalk(pace) ? "걷기" : "러닝";
  const [lat, lng] = route[0];
  // 카카오맵 길찾기: 도착지를 추천 구간의 출발점으로
  const directions = `https://map.kakao.com/link/to/${encodeURIComponent(`${course.name} 출발점`)},${lat},${lng}`;
  const cautions = cautionsOf(course, segment);

  // 누른 카드가 사라지므로 요약으로 포커스를 옮김 (#31)
  const titleRef = useRef(null);
  useEffect(() => titleRef.current.focus(), []);

  return (
    <Card className="p-4 sm:p-5 border-sea/25 shadow-sm">
      <h3
        ref={titleRef}
        tabIndex={-1}
        className="m-0 mb-3 text-lg font-bold text-foreground outline-0 scroll-mt-3 max-[800px]:scroll-mt-[calc(max(34vh,200px)+12px)]"
      >
        {course.name}
      </h3>
      <dl className="grid grid-cols-[auto_1fr] gap-x-4 gap-y-2 m-0 text-sm">
        <dt className="text-muted-foreground font-medium">거리</dt>
        <dd className="m-0 font-medium">{km}km {shape} · {mode} 약 {est.min}~{est.max}분</dd>
        <dt className="text-muted-foreground font-medium">출발점</dt>
        <dd className="m-0">
          {segment ? segment.startName || "지도의 출발 표시" : course.start.name}
          {segment?.startToiletM != null && ` · 화장실 약 ${segment.startToiletM}m`}
        </dd>
        <dt className="text-muted-foreground font-medium">출발 시각</dt>
        <dd className="m-0">
          {start ? `${start} 전 출발 (해가 지기 전에 마치도록)` : "일몰 시각을 확인하지 못했어요. 해가 지기 전에 마쳐 주세요."}
        </dd>
        <dt className="text-muted-foreground font-medium">주의할 점</dt>
        <dd className="m-0 text-warn font-medium">{cautions.join(" · ") || "없음"}</dd>
      </dl>

      {course.notice && <p className="mt-3 mb-0 text-xs font-medium text-warn">{course.notice}</p>}
      {isWalk(pace) && (
        <p className="mt-2.5 mb-0 text-xs text-muted-foreground">
          걷기에는 장비 대여를 안내하지 않아요. 카드 목록에서 페이스를 바꾸면 신청할 수 있어요.
        </p>
      )}

      <div className="flex flex-wrap items-center justify-end gap-2 mt-4 pt-3 border-t border-border/60">
        <a
          className={buttonVariants({ variant: "default" })}
          href={directions}
          target="_blank"
          rel="noreferrer"
        >
          <Navigation className="w-4 h-4" />
          출발점까지 길찾기
        </a>
        {near && (
          <Button type="button" variant="outline" onClick={onStation}>
            <MapPin className="w-4 h-4" />
            스테이션 이용 안내
          </Button>
        )}
        {/* 걷기 기준이면 러닝 장비 대여는 안내하지 않음 (#38) */}
        {!isWalk(pace) && (
          <Button type="button" variant="outline" onClick={onGearDrop}>
            <PackageCheck className="w-4 h-4" />
            기어 드롭 신청
          </Button>
        )}
        <Button type="button" variant="secondary" onClick={onBack}>
          <ArrowLeft className="w-4 h-4" />
          다른 코스 보기
        </Button>
      </div>
    </Card>
  );
}
