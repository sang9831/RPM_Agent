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
import java.util.function.Function;

/**
 * 기상청 기상특보 조회서비스(특보코드조회 getPwnCd)로 제주 특보를 확인합니다 (#11).
 * 강풍·호우·태풍·대설 주의보/경보가 좌표가 속한 특보구역에 발효 중이면 warning=true → 서버가 추천을 멈춥니다.
 *
 * 특보구역은 코드 대신 응답의 구역 이름(areaName)으로 맞춥니다 (포털에 제주 구역 코드표가 없음).
 * 좌표 → 구역은 한라산 정상 기준의 근사 판정입니다 ({@link #zonesOf}).
 */
@Service
public class WeatherWarningService {

    private static final Logger log = LoggerFactory.getLogger(WeatherWarningService.class);

    static final String PWN_CD_URL = "https://apis.data.go.kr/1360000/WthrWrnInfoService/getPwnCd";
    /** 제주지방기상청 */
    static final int JEJU_STN_ID = 184;
    /** 러닝을 멈추는 특보 종류: 1 강풍, 2 호우, 7 태풍, 8 대설 */
    static final Map<String, String> STOP_TYPES = Map.of("1", "강풍", "2", "호우", "7", "태풍", "8", "대설");
    /** 발효 상태로 보는 특보발표코드: 1 발표, 3 연장, 6 정정, 7 변경발표 (2 해제, 8 변경해제는 끝) */
    private static final Set<String> ACTIVE_COMMANDS = Set.of("1", "3", "6", "7");
    private static final Duration CACHE_TTL = Duration.ofMinutes(15);
    private static final DateTimeFormatter YMD = DateTimeFormatter.BASIC_ISO_DATE;
    private static final DateTimeFormatter YMDHM = DateTimeFormatter.ofPattern("yyyyMMddHHmm");

    /** 한라산 정상. 여기서 10km 안은 제주도산지로도 봄 */
    private static final double HALLA_LAT = 33.3617, HALLA_LNG = 126.5292;

    public record Active(String area, String type, String stress, LocalDateTime since) {
        public String label() { return area + " " + type + stress; }
    }

    private record Cached(Instant fetchedAt, List<Active> active) {}

    private final String serviceKey;
    private final Clock clock;
    private final Function<URI, String> http;
    private final JsonMapper mapper = JsonMapper.builder().build();
    private volatile Cached cache;

    @Autowired
    public WeatherWarningService(AppProperties props) {
        this(props.publicData() == null ? "" : props.publicData().serviceKey(),
                Clock.system(WeatherService.KST), WeatherService.defaultHttp());
    }

    WeatherWarningService(String serviceKey, Clock clock, Function<URI, String> http) {
        this.serviceKey = serviceKey == null ? "" : serviceKey.trim();
        this.clock = clock;
        this.http = http;
    }

    /**
     * @return warning(특보 있음), warningType(예: "제주도서부 강풍주의보"), warningChecked(조회 성공 여부)
     */
    public Map<String, Object> check(double lat, double lng) {
        Map<String, Object> out = new LinkedHashMap<>();
        List<Active> active;
        try {
            active = activeWarnings();
        } catch (RuntimeException e) {
            log.warn("기상특보 조회 실패: {}", e.getMessage());
            out.put("warning", false);
            out.put("warningType", null);
            out.put("warningChecked", false);
            return out;
        }
        Set<String> zones = zonesOf(lat, lng);
        List<String> hits = active.stream()
                .filter(a -> zones.stream().anyMatch(z -> a.area().contains(z)))
                .map(Active::label).distinct().toList();
        out.put("warning", !hits.isEmpty());
        out.put("warningType", hits.isEmpty() ? null : String.join(", ", hits));
        out.put("warningChecked", true);
        out.put("warningZones", zones);
        return out;
    }

    /**
     * 좌표가 속한 제주 특보구역 (근사). 추자도는 위도로, 나머지는 한라산 정상 기준 동·서·남·북으로 나누고,
     * 정상에서 10km 안이면 산지도 함께 넣습니다 (둘레길처럼 산지 경계 코스는 두 구역 특보를 모두 봄).
     */
    static Set<String> zonesOf(double lat, double lng) {
        Set<String> zones = new LinkedHashSet<>();
        if (lat >= 33.85) {
            zones.add("추자도");
            return zones;
        }
        if (lng >= 126.72) zones.add("제주도동부");
        else if (lng <= 126.36) zones.add("제주도서부");
        else zones.add(lat >= HALLA_LAT ? "제주도북부" : "제주도남부");
        double dy = (lat - HALLA_LAT) * 110.574;
        double dx = (lng - HALLA_LNG) * 111.320 * Math.cos(Math.toRadians(HALLA_LAT));
        if (Math.hypot(dx, dy) <= 10.0) zones.add("제주도산지");
        return zones;
    }

    /** 지금 발효 중인 러닝 중지 특보 (15분 캐시) */
    List<Active> activeWarnings() {
        if (serviceKey.isEmpty()) {
            throw new IllegalStateException("서비스 키 없음");
        }
        Instant now = clock.instant();
        Cached c = cache;
        if (c != null && c.fetchedAt().plus(CACHE_TTL).isAfter(now)) {
            return c.active();
        }
        LocalDate today = LocalDate.now(clock);
        List<Active> active = parse(http.apply(uri(today.minusDays(3), today)));
        cache = new Cached(now, active);
        return active;
    }

    URI uri(LocalDate from, LocalDate to) {
        String k = serviceKey.contains("%") ? serviceKey : URLEncoder.encode(serviceKey, StandardCharsets.UTF_8);
        return URI.create(PWN_CD_URL + "?serviceKey=" + k + "&pageNo=1&numOfRows=500&dataType=JSON"
                + "&stnId=" + JEJU_STN_ID + "&fromTmFc=" + from.format(YMD) + "&toTmFc=" + to.format(YMD));
    }

    /**
     * 구역·특보종류별로 가장 최근 발표를 보고, 발표·연장·정정·변경발표면 발효 중, 해제면 끝으로 봅니다.
     * 취소된 특보(cancel=1)는 건너뜁니다. 결과가 없으면(NO_DATA, 03) 특보 없음.
     */
    List<Active> parse(String body) {
        JsonNode root;
        try {
            root = mapper.readTree(body);
        } catch (RuntimeException e) {
            throw new IllegalStateException("JSON이 아닌 응답: " + body.substring(0, Math.min(200, body.length())));
        }
        JsonNode header = root.path("response").path("header");
        String code = header.path("resultCode").asString("");
        if ("03".equals(code)) return List.of();   // NO_DATA: 기간 안에 특보 없음
        if (!"00".equals(code)) {
            String err = root.path("OpenAPI_ServiceResponse").path("cmmMsgHeader").path("errMsg").asString("");
            throw new IllegalStateException("resultCode=" + code + " " + header.path("resultMsg").asString("") + err);
        }
        Map<String, JsonNode> latest = new HashMap<>();
        for (JsonNode item : root.path("response").path("body").path("items").path("item")) {
            if ("1".equals(item.path("cancel").asString("0"))) continue;
            String var = item.path("warnVar").asString("");
            if (!STOP_TYPES.containsKey(var)) continue;
            String key = item.path("areaName").asString("") + "|" + var;
            JsonNode prev = latest.get(key);
            if (prev == null || order(item).compareTo(order(prev)) >= 0) latest.put(key, item);
        }
        List<Active> active = new ArrayList<>();
        for (JsonNode item : latest.values()) {
            if (!ACTIVE_COMMANDS.contains(item.path("command").asString(""))) continue;
            String stress = "1".equals(item.path("warnStress").asString("0")) ? "경보" : "주의보";
            active.add(new Active(item.path("areaName").asString(""),
                    STOP_TYPES.get(item.path("warnVar").asString("")), stress, time(item.path("startTime").asString(""))));
        }
        active.sort(Comparator.comparing(Active::area).thenComparing(Active::type));
        return active;
    }

    /** 같은 구역·종류 안에서 나중 발표가 이김 (발표시각, 발표번호 순) */
    private static String order(JsonNode item) {
        return item.path("tmFc").asString("") + String.format("%05d", item.path("tmSeq").asInt(0));
    }

    private static LocalDateTime time(String v) {
        try {
            return v.length() >= 12 ? LocalDateTime.parse(v.substring(0, 12), YMDHM) : null;
        } catch (RuntimeException e) {
            return null;
        }
    }
}
