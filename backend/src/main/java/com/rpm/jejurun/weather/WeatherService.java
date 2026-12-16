package com.rpm.jejurun.weather;

import com.rpm.jejurun.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * 날씨·일출일몰.
 * 날씨는 기상청 단기예보 조회서비스(공공데이터포털, DATA_GO_KR_SERVICE_KEY)로 가져옵니다 (#10).
 * TODO
 *  - 기상청 기상특보 조회서비스: 강풍·호우 특보 → warning=true (#11)
 *  - 한국천문연구원 출몰시각 정보 (#12)
 *  - 타임아웃·재시도·대체 응답 (#14)
 */
@Service
public class WeatherService {

    private static final Logger log = LoggerFactory.getLogger(WeatherService.class);

    static final String VILAGE_FCST_URL = "https://apis.data.go.kr/1360000/VilageFcstInfoService_2.0/getVilageFcst";
    static final ZoneId KST = ZoneId.of("Asia/Seoul");
    /** 발표 시각 (02시부터 3시간마다). 발표 뒤 약 10분 지나야 조회됨 */
    private static final int[] BASE_HOURS = {2, 5, 8, 11, 14, 17, 20, 23};
    private static final Duration PUBLISH_DELAY = Duration.ofMinutes(10);
    /** 요청 시각에서 이만큼 안에 예보 시각이 없으면 예보 없음으로 봄 (예보는 1시간 간격) */
    private static final Duration MAX_GAP = Duration.ofMinutes(90);
    private static final Duration CACHE_TTL = Duration.ofHours(1);
    private static final DateTimeFormatter YMD = DateTimeFormatter.BASIC_ISO_DATE;
    private static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("HHmm");

    private final String serviceKey;
    private final Clock clock;
    private final Function<URI, String> http;
    private final JsonMapper mapper = JsonMapper.builder().build();
    private final Map<String, Cached> cache = new ConcurrentHashMap<>();

    /** 격자·발표 시각별 예보: 예보 시각 → 항목(TMP, WSD …) → 값 */
    private record Cached(Instant fetchedAt, NavigableMap<LocalDateTime, Map<String, String>> slots) {}

    @Autowired
    public WeatherService(AppProperties props) {
        this(props.publicData() == null ? "" : props.publicData().serviceKey(), Clock.system(KST), defaultHttp());
    }

    WeatherService(String serviceKey, Clock clock, Function<URI, String> http) {
        this.serviceKey = serviceKey == null ? "" : serviceKey.trim();
        this.clock = clock;
        this.http = http;
    }

    public Map<String, Object> forecast(double lat, double lng, String datetime) {
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDateTime at = datetime == null ? now : LocalDateTime.parse(datetime);
        if (at.isBefore(now)) at = now;  // 지난 시각은 지금 날씨로

        if (serviceKey.isEmpty()) {
            return unavailable("날씨 정보를 가져올 수 없어요 (서비스 키 없음)");
        }
        int[] grid = KmaGrid.toGrid(lat, lng);
        LocalDateTime base = baseTime(now);
        NavigableMap<LocalDateTime, Map<String, String>> slots;
        try {
            slots = load(grid, base);
        } catch (RuntimeException e) {
            log.warn("기상청 단기예보 조회 실패 nx={} ny={} base={}: {}", grid[0], grid[1], base, e.getMessage());
            return unavailable("날씨 정보를 가져오지 못했어요");
        }

        Map.Entry<LocalDateTime, Map<String, String>> slot = nearest(slots, at);
        if (slot == null) {
            return unavailable("아직 예보가 없어요");
        }
        Map<String, String> v = slot.getValue();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("forecastAvailable", true);
        out.put("datetime", slot.getKey().toString());
        out.put("sky", skyText(v.get("SKY"), v.get("PTY")));
        out.put("tempC", number(v.get("TMP")));
        out.put("windMs", number(v.get("WSD")));
        out.put("rainProb", v.get("POP") == null ? null : (int) Math.round(number(v.get("POP"))));
        out.put("warning", false);       // 특보 있으면 true → 서버가 추천 중지 (#11)
        out.put("warningType", null);
        out.put("source", "기상청 단기예보 " + base.format(YMD) + " " + base.format(HM) + " 발표");
        return out;
    }

    public Map<String, Object> sunTimes(String date) {
        LocalDate d = date == null ? LocalDate.now(clock) : LocalDate.parse(date);
        return Map.of("date", d.toString(), "sunrise", "07:30", "sunset", "17:30", "sampleData", true);
    }

    // ---- 기상청 단기예보 ----

    /** 지금 조회할 수 있는 가장 최근 발표 시각. 02:10 전이면 전날 23시 */
    static LocalDateTime baseTime(LocalDateTime now) {
        LocalDateTime t = now.minus(PUBLISH_DELAY);
        for (int i = BASE_HOURS.length - 1; i >= 0; i--) {
            if (t.getHour() >= BASE_HOURS[i]) {
                return t.toLocalDate().atTime(BASE_HOURS[i], 0);
            }
        }
        return t.toLocalDate().minusDays(1).atTime(23, 0);
    }

    private NavigableMap<LocalDateTime, Map<String, String>> load(int[] grid, LocalDateTime base) {
        String key = grid[0] + "," + grid[1] + "@" + base;
        Instant now = clock.instant();
        Cached c = cache.get(key);
        if (c != null && c.fetchedAt().plus(CACHE_TTL).isAfter(now)) {
            return c.slots();
        }
        cache.entrySet().removeIf(e -> e.getValue().fetchedAt().plus(CACHE_TTL).isBefore(now));
        NavigableMap<LocalDateTime, Map<String, String>> slots = parse(http.apply(uri(grid, base)));
        cache.put(key, new Cached(now, slots));
        return slots;
    }

    URI uri(int[] grid, LocalDateTime base) {
        // 포털의 Encoding 키(%가 들어 있음)는 그대로, Decoding 키는 인코딩해서 보냄
        String k = serviceKey.contains("%") ? serviceKey : URLEncoder.encode(serviceKey, StandardCharsets.UTF_8);
        return URI.create(VILAGE_FCST_URL + "?serviceKey=" + k
                + "&pageNo=1&numOfRows=2000&dataType=JSON"
                + "&base_date=" + base.format(YMD) + "&base_time=" + base.format(HM)
                + "&nx=" + grid[0] + "&ny=" + grid[1]);
    }

    NavigableMap<LocalDateTime, Map<String, String>> parse(String body) {
        JsonNode root;
        try {
            root = mapper.readTree(body);
        } catch (RuntimeException e) {
            // 키 오류 등은 XML(OpenAPI_ServiceResponse)로 옴
            throw new IllegalStateException("JSON이 아닌 응답: " + body.substring(0, Math.min(200, body.length())));
        }
        JsonNode header = root.path("response").path("header");
        if (!"00".equals(header.path("resultCode").asString())) {
            throw new IllegalStateException("resultCode=" + header.path("resultCode").asString()
                    + " " + header.path("resultMsg").asString());
        }
        NavigableMap<LocalDateTime, Map<String, String>> slots = new TreeMap<>();
        for (JsonNode item : root.path("response").path("body").path("items").path("item")) {
            LocalDateTime t = LocalDateTime.of(
                    LocalDate.parse(item.path("fcstDate").asString(), YMD),
                    LocalTime.parse(item.path("fcstTime").asString(), HM));
            slots.computeIfAbsent(t, x -> new HashMap<>())
                    .put(item.path("category").asString(), item.path("fcstValue").asString());
        }
        return slots;
    }

    /** 요청 시각에 가장 가까운 예보 시각 (기온이 있는 시각만) */
    private static Map.Entry<LocalDateTime, Map<String, String>> nearest(
            NavigableMap<LocalDateTime, Map<String, String>> slots, LocalDateTime at) {
        Map.Entry<LocalDateTime, Map<String, String>> best = null;
        long bestGap = Long.MAX_VALUE;
        for (var e : slots.entrySet()) {
            if (!e.getValue().containsKey("TMP")) continue;
            long gap = Math.abs(Duration.between(at, e.getKey()).toMinutes());
            if (gap < bestGap) { bestGap = gap; best = e; }
        }
        return best != null && bestGap <= MAX_GAP.toMinutes() ? best : null;
    }

    /** 강수형태(PTY)가 있으면 우선, 없으면 하늘상태(SKY) */
    static String skyText(String sky, String pty) {
        switch (pty == null ? "0" : pty) {
            case "1": return "비";
            case "2": return "비 또는 눈";
            case "3": return "눈";
            case "4": return "소나기";
            default: break;
        }
        return switch (sky == null ? "" : sky) {
            case "1" -> "맑음";
            case "3" -> "구름많음";
            case "4" -> "흐림";
            default -> "알 수 없음";
        };
    }

    private static Double number(String v) {
        if (v == null) return null;
        try {
            return Double.parseDouble(v);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Map<String, Object> unavailable(String message) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("forecastAvailable", false);
        out.put("warning", false);
        out.put("message", message);
        return out;
    }

    private static Function<URI, String> defaultHttp() {
        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        return uri -> {
            try {
                HttpResponse<String> res = client.send(
                        HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(10)).GET().build(),
                        HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                if (res.statusCode() != 200) {
                    // 키 오류는 403과 함께 OpenAPI_ServiceResponse(errMsg)로 옴
                    String b = res.body() == null ? "" : res.body().replaceAll("\\s+", " ");
                    throw new IllegalStateException("HTTP " + res.statusCode() + " " + b.substring(0, Math.min(200, b.length())));
                }
                return res.body();
            } catch (java.io.IOException e) {
                throw new IllegalStateException(e.getMessage(), e);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("중단됨", e);
            }
        };
    }
}
