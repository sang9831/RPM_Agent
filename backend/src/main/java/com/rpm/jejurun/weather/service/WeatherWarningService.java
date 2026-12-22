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
 * 출발이 24시간 뒤부터면 warning=false와 warningNotice → 추천하고 화면에 경고를 붙입니다.
 *
 * 실제 응답 확인 (2026-12-16):
 *  - 제주 특보도 전국 stnId=108로 조회됨 (184는 NO_DATA)
 *  - 제주 육상 특보구역 10개: {@link #JEJU_ZONES}. 바다 구역(제주도동부앞바다 등)과 헷갈리지 않게 코드로 맞춤
 *  - 조회 기간은 오늘부터 60일 전까지
 * 좌표 → 구역은 근사 판정입니다 ({@link #zonesOf}).
 */
@Service
public class WeatherWarningService {

    private static final Logger log = LoggerFactory.getLogger(WeatherWarningService.class);

    static final String PWN_CD_URL = "https://apis.data.go.kr/1360000/WthrWrnInfoService/getPwnCd";
    /** 특보 조회에 실패했을 때 (안전 쪽: 추천은 하되 직접 확인하도록 알림) */
    public static final String CHECK_FAILED = "기상특보를 확인하지 못했어요. 출발 전에 기상청 날씨누리에서 특보를 꼭 확인해 주세요.";
    /** 전국 (제주 특보도 여기로 나옴) */
    static final int STN_ID = 108;
    /** 제주 육상 특보구역 코드 → 이름 */
    static final Map<String, String> JEJU_ZONES = Map.of(
            "L1091320", "제주시북부", "L1091330", "제주시동부", "L1091310", "제주시서부", "L1091340", "제주시중산간",
            "L1091420", "서귀포시남부", "L1091430", "서귀포시동부", "L1091410", "서귀포시서부", "L1091440", "서귀포시중산간",
            "L1090500", "제주도산지", "L1091000", "추자도");
    /** 러닝을 멈추는 특보 종류: 1 강풍, 2 호우, 7 태풍, 8 대설 */
    static final Map<String, String> STOP_TYPES = Map.of("1", "강풍", "2", "호우", "7", "태풍", "8", "대설");
    /** 발효 상태로 보는 특보발표코드: 1 발표, 3 연장, 6 정정, 7 변경발표 (2 해제, 8 변경해제는 끝) */
    private static final Set<String> ACTIVE_COMMANDS = Set.of("1", "3", "6", "7");
    /** 이만큼 뒤에 출발하면 멈추지 않고 경고만. 발효 중인 특보에는 해제 시각이 없어 시간으로 정함 (60일치에서 24시간 뒤에도 발효 중 28%) */
    private static final Duration STOP_WITHIN = Duration.ofHours(24);
    private static final DateTimeFormatter NOTICE_TIME = DateTimeFormatter.ofPattern("M월 d일 HH:mm");
    private static final Duration CACHE_TTL = Duration.ofMinutes(15);
    private static final DateTimeFormatter YMD = DateTimeFormatter.BASIC_ISO_DATE;
    private static final DateTimeFormatter YMDHM = DateTimeFormatter.ofPattern("yyyyMMddHHmm");

    /** 한라산 정상 */
    private static final double HALLA_LAT = 33.3617, HALLA_LNG = 126.5292;
    /** 구역 경계 근처면 양쪽 구역 특보를 모두 봄 (km) */
    private static final double MARGIN_KM = 3.0;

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
                Clock.system(WeatherService.KST), WeatherService.defaultHttp("기상청 기상특보"));
    }

    WeatherWarningService(String serviceKey, Clock clock, Function<URI, String> http) {
        this.serviceKey = serviceKey == null ? "" : serviceKey.trim();
        this.clock = clock;
        this.http = http;
    }

    /**
     * @param datetime 출발 시각. null이면 지금 출발로 봄
     * @return warning(특보로 추천을 멈춤), warningType(예: "제주도서부 강풍주의보"), warningChecked(조회 성공 여부),
     *         warningNotice(특보가 있지만 24시간 뒤부터 출발이라 멈추지 않을 때의 경고)
     */
    public Map<String, Object> check(double lat, double lng, String datetime) {
        Map<String, Object> out = new LinkedHashMap<>();
        List<Active> active;
        try {
            active = activeWarnings();
        } catch (RuntimeException e) {
            log.warn("기상특보 조회 실패: {}", e.getMessage());
            out.put("warning", false);
            out.put("warningType", null);
            out.put("warningChecked", false);
            out.put("warningMessage", CHECK_FAILED);
            return out;
        }
        Set<String> zones = zonesOf(lat, lng);
        List<String> hits = active.stream()
                .filter(a -> zones.contains(a.area()))
                .map(Active::label).distinct().toList();
        String type = hits.isEmpty() ? null : String.join(", ", hits);
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDateTime at = datetime == null ? now : LocalDateTime.parse(datetime);
        boolean later = !at.isBefore(now.plus(STOP_WITHIN));
        out.put("warning", type != null && !later);
        out.put("warningType", type);
        if (type != null && later) {
            out.put("warningNotice", "지금 " + type + "가 발효 중이에요. " + at.format(NOTICE_TIME)
                    + " 출발로 보고 추천했으니, 출발 전에 해제됐는지 꼭 확인해 주세요.");
        }
        out.put("warningChecked", true);
        out.put("warningZones", zones);
        return out;
    }

    /**
     * 좌표가 속한 제주 특보구역 (근사). 경계 근처는 양쪽을 다 넣어 특보를 놓치지 않게 합니다.
     *  - 추자도: 위도 33.85 이상
     *  - 제주시/서귀포시: 한라산 정상을 지나는 시 경계 근사선(서쪽 고산 ~ 정상 ~ 동쪽 성산 북쪽)의 북쪽/남쪽
     *  - 해안 구역: 정상에서 10km 밖. 경도 126.42 이하 서부, 126.62 이상 동부, 그 사이는 제주시북부/서귀포시남부
     *  - 중산간: 정상에서 5~12km, 산지: 정상에서 10km 안
     */
    static Set<String> zonesOf(double lat, double lng) {
        Set<String> zones = new LinkedHashSet<>();
        if (lat >= 33.85) {
            zones.add("추자도");
            return zones;
        }
        double kx = 111.320 * Math.cos(Math.toRadians(HALLA_LAT)), ky = 110.574;
        double r = Math.hypot((lng - HALLA_LNG) * kx, (lat - HALLA_LAT) * ky);

        // 시 경계까지 남북 거리(km): 양수면 제주시 쪽
        double boundaryLat = lng <= HALLA_LNG
                ? 33.29 + (lng - 126.16) / (HALLA_LNG - 126.16) * (HALLA_LAT - 33.29)
                : HALLA_LAT + (lng - HALLA_LNG) / (126.90 - HALLA_LNG) * (33.48 - HALLA_LAT);
        double north = (lat - boundaryLat) * ky;
        List<String> cities = new ArrayList<>();
        if (north > -MARGIN_KM) cities.add("제주시");
        if (north < MARGIN_KM) cities.add("서귀포시");

        double marginLng = MARGIN_KM / kx;
        for (String city : cities) {
            if (r >= 10) {
                if (lng <= 126.42 + marginLng) zones.add(city + "서부");
                if (lng >= 126.62 - marginLng) zones.add(city + "동부");
                if (lng > 126.42 - marginLng && lng < 126.62 + marginLng) zones.add(city + ("제주시".equals(city) ? "북부" : "남부"));
            }
            if (r >= 5 && r <= 12) zones.add(city + "중산간");
        }
        if (r <= 10) zones.add("제주도산지");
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
        return URI.create(PWN_CD_URL + "?serviceKey=" + k + "&pageNo=1&numOfRows=1000&dataType=JSON"
                + "&stnId=" + STN_ID + "&fromTmFc=" + from.format(YMD) + "&toTmFc=" + to.format(YMD));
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
        JsonNode items = root.path("response").path("body").path("items").path("item");
        // 1건이면 배열이 아니라 객체로 올 수 있음
        List<JsonNode> list = new ArrayList<>();
        if (items.isArray()) items.forEach(list::add); else if (items.isObject()) list.add(items);
        for (JsonNode item : list) {
            String zone = JEJU_ZONES.get(item.path("areaCode").asString(""));
            if (zone == null) continue;   // 제주 육상 구역만 (바다·다른 지역 제외)
            if ("1".equals(item.path("cancel").asString("0"))) continue;
            String var = item.path("warnVar").asString("");
            if (!STOP_TYPES.containsKey(var)) continue;
            String key = zone + "|" + var;
            JsonNode prev = latest.get(key);
            if (prev == null || order(item).compareTo(order(prev)) >= 0) latest.put(key, item);
        }
        List<Active> active = new ArrayList<>();
        for (JsonNode item : latest.values()) {
            if (!ACTIVE_COMMANDS.contains(item.path("command").asString(""))) continue;
            String stress = "1".equals(item.path("warnStress").asString("0")) ? "경보" : "주의보";
            active.add(new Active(JEJU_ZONES.get(item.path("areaCode").asString("")),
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
