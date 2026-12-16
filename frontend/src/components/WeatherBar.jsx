/** 추천 결과 위쪽의 오늘 날씨 (도구 결과 값을 그대로 표시) */
export default function WeatherBar({ weather, sun }) {
  if (!weather) return null;
  const text =
    weather.forecastAvailable === false
      ? weather.message || "아직 예보가 없어요"
      : `${weather.sky} · ${weather.tempC}℃ · 바람 ${weather.windMs}m/s · 강수 ${weather.rainProb}%` +
        (sun ? ` · 일출 ${sun.sunrise} · 일몰 ${sun.sunset}` : "");
  return (
    <div className="weather">
      {text}
      {weather.warningChecked === false && (
        <div className="weather-caution">⚠ {weather.warningMessage || "기상특보를 확인하지 못했어요. 출발 전에 꼭 확인해 주세요."}</div>
      )}
    </div>
  );
}
