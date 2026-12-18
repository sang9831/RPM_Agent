package com.rpm.jejurun.weather.service;

import com.rpm.jejurun.config.properties.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * 일출·일몰 (#12). 한국천문연구원 출몰시각 정보(위치별 조회 getLCRiseSetInfo)를 먼저 쓰고,
 * 키가 없거나 조회에 실패하면 천문 계산(NOAA 태양 위치 계산식, 오차 1~2분)으로 답합니다.
 * 결과는 날짜·위치(0.1도 단위)별로 캐시합니다 (하루 값이 바뀌지 않음).
 *
 * 실제 응답 확인 (2026-12-16): 천문연구원은 요청 좌표에서 가장 가까운 관측 지점(제주, 서귀포, 추자도, 제주레이더 등)
 * 값으로 답합니다. 계산값은 제주 4개 날짜·지점에서 천문연구원 값과 1분 안으로 맞았습니다.
 */
@Service
public class SunTimesService {

    private static final Logger log = LoggerFactory.getLogger(SunTimesService.class);

    static final String KASI_URL = "https://apis.data.go.kr/B090041/openapi/service/RiseSetInfoService/getLCRiseSetInfo";
    /** 위치를 안 주면 제주시청 */
    static final double JEJU_LAT = 33.4996, JEJU_LNG = 126.5312;
    private static final DateTimeFormatter YMD = DateTimeFormatter.BASIC_ISO_DATE;
    private static final int MAX_CACHE = 500;

    private final String serviceKey;
    private final Clock clock;
    private final Function<URI, String> http;
    private final JsonMapper mapper = JsonMapper.builder().build();
    private final Map<String, Map<String, Object>> cache = new ConcurrentHashMap<>();

    @Autowired
    public SunTimesService(AppProperties props) {
        this(props.publicData() == null ? "" : props.publicData().serviceKey(),
                Clock.system(WeatherService.KST), WeatherService.defaultHttp("천문연구원 출몰시각"));
    }

    SunTimesService(String serviceKey, Clock clock, Function<URI, String> http) {
        this.serviceKey = serviceKey == null ? "" : serviceKey.trim();
        this.clock = clock;
        this.http = http;
    }

    /** @return date, sunrise, sunset ("HH:mm"), civilDusk(시민박명 끝, 있을 때), source */
    public Map<String, Object> sunTimes(String date, Double lat, Double lng) {
        LocalDate d = date == null || date.isBlank() ? LocalDate.now(clock) : LocalDate.parse(date);
        double la = lat == null ? JEJU_LAT : lat, ln = lng == null ? JEJU_LNG : lng;
        String key = d + "@" + Math.round(la * 10) + "," + Math.round(ln * 10);
        Map<String, Object> hit = cache.get(key);
        if (hit != null) return hit;

        Map<String, Object> out = null;
        if (!serviceKey.isEmpty()) {
            try {
                out = fromKasi(d, la, ln);
            } catch (RuntimeException e) {
                log.warn("천문연구원 출몰시각 조회 실패, 계산값 사용: {}", e.getMessage());
            }
        }
        if (out == null) out = calculate(d, la, ln);
        if (cache.size() > MAX_CACHE) cache.clear();
        cache.put(key, out);
        return out;
    }

    // ---- 한국천문연구원 ----

    URI uri(LocalDate d, double lat, double lng) {
        String k = serviceKey.contains("%") ? serviceKey : URLEncoder.encode(serviceKey, StandardCharsets.UTF_8);
        return URI.create(KASI_URL + "?serviceKey=" + k + "&locdate=" + d.format(YMD)
                + "&longitude=" + String.format("%.4f", lng) + "&latitude=" + String.format("%.4f", lat)
                + "&dnYn=Y&_type=json");
    }

    Map<String, Object> fromKasi(LocalDate d, double lat, double lng) {
        String body = http.apply(uri(d, lat, lng));
        JsonNode root;
        try {
            root = mapper.readTree(body);
        } catch (RuntimeException e) {
            throw new IllegalStateException("JSON이 아닌 응답: " + body.substring(0, Math.min(200, body.length())));
        }
        String code = root.path("response").path("header").path("resultCode").asString("");
        if (!"00".equals(code)) {
            String err = root.path("OpenAPI_ServiceResponse").path("cmmMsgHeader").path("errMsg").asString("");
            throw new IllegalStateException("resultCode=" + code + " " + err);
        }
        JsonNode item = root.path("response").path("body").path("items").path("item");
        if (item.isArray()) item = item.path(0);
        String sunrise = hhmm(item.path("sunrise").asString(""));
        String sunset = hhmm(item.path("sunset").asString(""));
        if (sunrise == null || sunset == null) {
            throw new IllegalStateException("일출·일몰 값 없음");
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("date", d.toString());
        out.put("sunrise", sunrise);
        out.put("sunset", sunset);
        String dusk = hhmm(item.path("civile").asString(""));
        if (dusk != null) out.put("civilDusk", dusk);
        out.put("source", "한국천문연구원");
        return out;
    }

    /** "1729  " 또는 1729 → "17:29" */
    static String hhmm(String v) {
        String t = v == null ? "" : v.trim();
        if (!t.matches("\\d{3,4}")) return null;
        if (t.length() == 3) t = "0" + t;
        return t.substring(0, 2) + ":" + t.substring(2);
    }

    // ---- 천문 계산 (키가 없거나 조회 실패 시) ----

    /** NOAA 일출·일몰 계산식. 대기 굴절 포함 천정거리 90.833도, 한국 표준시(UTC+9) */
    static Map<String, Object> calculate(LocalDate d, double lat, double lng) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("date", d.toString());
        out.put("sunrise", format(solarEventMinutes(d, lat, lng, true)));
        out.put("sunset", format(solarEventMinutes(d, lat, lng, false)));
        out.put("source", "천문 계산");
        return out;
    }

    /** 자정부터 분 (한국 표준시) */
    static double solarEventMinutes(LocalDate d, double lat, double lng, boolean rise) {
        int n = d.getDayOfYear();
        double gamma = 2 * Math.PI / (d.lengthOfYear()) * (n - 1);
        double eqTime = 229.18 * (0.000075 + 0.001868 * Math.cos(gamma) - 0.032077 * Math.sin(gamma)
                - 0.014615 * Math.cos(2 * gamma) - 0.040849 * Math.sin(2 * gamma));
        double decl = 0.006918 - 0.399912 * Math.cos(gamma) + 0.070257 * Math.sin(gamma)
                - 0.006758 * Math.cos(2 * gamma) + 0.000907 * Math.sin(2 * gamma)
                - 0.002697 * Math.cos(3 * gamma) + 0.00148 * Math.sin(3 * gamma);
        double latR = Math.toRadians(lat);
        double cosHa = Math.cos(Math.toRadians(90.833)) / (Math.cos(latR) * Math.cos(decl)) - Math.tan(latR) * Math.tan(decl);
        double ha = Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, cosHa))));
        double utcMinutes = 720 - 4 * (lng + (rise ? ha : -ha)) - eqTime;
        return utcMinutes + 9 * 60;
    }

    private static String format(double minutes) {
        int m = (int) Math.round(minutes);
        return LocalTime.of((m / 60) % 24, m % 60).toString();
    }
}
