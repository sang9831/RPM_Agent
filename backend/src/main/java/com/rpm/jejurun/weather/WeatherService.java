package com.rpm.jejurun.weather;

import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 날씨·일출일몰. 지금은 예시 값을 돌려줍니다.
 * TODO
 *  - 기상청 단기예보 조회서비스: 좌표 → 격자(nx, ny) 변환 후 조회 (공공데이터포털 DATA_GO_KR_SERVICE_KEY)
 *  - 기상청 기상특보 조회서비스: 강풍·호우 특보 → warning=true
 *  - 한국천문연구원 출몰시각 정보
 *  - 지역별 1시간 캐시
 */
@Service
public class WeatherService {

    private static final int FORECAST_DAYS = 3;

    public Map<String, Object> forecast(double lat, double lng, String datetime) {
        Map<String, Object> out = new LinkedHashMap<>();
        LocalDateTime at = datetime == null ? LocalDateTime.now() : LocalDateTime.parse(datetime);
        if (ChronoUnit.DAYS.between(LocalDate.now(), at.toLocalDate()) > FORECAST_DAYS) {
            out.put("forecastAvailable", false);
            out.put("warning", false);
            out.put("message", "아직 예보가 없어요");
            return out;
        }
        out.put("forecastAvailable", true);
        out.put("datetime", at.toString());
        out.put("sky", "맑음");
        out.put("tempC", 12.0);
        out.put("windMs", 4.0);
        out.put("rainProb", 10);
        out.put("warning", false);       // 특보 있으면 true → 서버가 추천 중지
        out.put("warningType", null);
        out.put("sampleData", true);
        return out;
    }

    public Map<String, Object> sunTimes(String date) {
        LocalDate d = date == null ? LocalDate.now() : LocalDate.parse(date);
        return Map.of("date", d.toString(), "sunrise", "07:30", "sunset", "17:30", "sampleData", true);
    }
}
