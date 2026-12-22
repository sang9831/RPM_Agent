import { AlertTriangle, CloudSun } from "lucide-react";

/** 추천 결과 위쪽의 오늘 날씨 (도구 결과 값을 그대로 표시) */
export default function WeatherBar({ weather, sun }) {
  if (!weather) return null;
  const text =
    weather.forecastAvailable === false
      ? weather.message || "아직 예보가 없어요"
      : `${weather.sky} · ${weather.tempC}℃ · 바람 ${weather.windMs}m/s · 강수 ${weather.rainProb}%` +
        (sun ? ` · 일출 ${sun.sunrise} · 일몰 ${sun.sunset}` : "");
  return (
    <div className="rounded-xl border border-sea/15 bg-sea-light/70 px-3.5 py-2.5 text-xs sm:text-sm text-foreground">
      <div className="flex items-start gap-2">
        <CloudSun className="w-4 h-4 text-sea shrink-0 mt-0.5" aria-hidden="true" />
        <span className="leading-relaxed font-medium">{text}</span>
      </div>
      {(weather.warningChecked === false || weather.warningNotice) && (
        <div className="mt-1.5 flex items-start gap-1.5 text-xs font-medium text-amber-800 bg-amber-50 border border-amber-200/80 rounded-lg px-2.5 py-1.5">
          <AlertTriangle className="w-3.5 h-3.5 shrink-0 mt-0.5 text-amber-600" aria-hidden="true" />
          <span>{weather.warningNotice || weather.warningMessage || "기상특보를 확인하지 못했어요. 출발 전에 꼭 확인해 주세요."}</span>
        </div>
      )}
    </div>
  );
}
