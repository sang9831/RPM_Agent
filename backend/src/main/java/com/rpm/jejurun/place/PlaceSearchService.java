package com.rpm.jejurun.place;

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
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;

/**
 * 장소 이름 → 좌표 (#13). 카카오 로컬 API를 서버에서만 부릅니다 (REST 키는 화면에 나가지 않음).
 *  1) 주소 검색: "애월", "한림", "중문"처럼 지역 이름이면 제주 안의 읍·면·동 중심 좌표
 *     (키워드 검색은 "애월" → 올레길 16코스 시작점처럼 지역 안의 명소를 줌)
 *  2) 키워드 검색: 제주 범위(rect)와 전국으로 같이 찾음
 *     - 전국 결과가 제주 결과보다 훨씬 많고 전국 1위가 제주 밖이면 제주 밖 장소로 봄
 *       ("해운대" → 제주 4건(해운대양곱창 등) vs 전국 28,484건(해운대해수욕장))
 *     - 아니면 제주 결과 상위 1개 + 후보 이름
 *  3) 키가 없거나 호출에 실패하면 자주 나오는 제주 지역 이름 몇 개만 예시 좌표로 답함
 */
@Service
public class PlaceSearchService {

    private static final Logger log = LoggerFactory.getLogger(PlaceSearchService.class);

    static final String KEYWORD_URL = "https://dapi.kakao.com/v2/local/search/keyword.json";
    static final String ADDRESS_URL = "https://dapi.kakao.com/v2/local/search/address.json";
    /** 전국 결과가 제주 결과의 이만큼 배를 넘으면 제주 밖 장소로 봄 */
    static final int OUTSIDE_RATIO = 10;
    /** 제주 본섬 + 추자도·우도·마라도 (경도 최소, 위도 최소, 경도 최대, 위도 최대) */
    static final double MIN_LNG = 126.0, MIN_LAT = 33.0, MAX_LNG = 127.0, MAX_LAT = 34.05;
    static final int CANDIDATES = 5;
    private static final int MAX_CACHE = 500;

    /** 키가 없거나 호출이 실패할 때만 쓰는 대략 좌표 */
    static final Map<String, double[]> FALLBACK = new LinkedHashMap<>();
    static {
        FALLBACK.put("제주공항", new double[]{33.5070, 126.4930});
        FALLBACK.put("제주시", new double[]{33.4996, 126.5312});
        FALLBACK.put("서귀포", new double[]{33.2541, 126.5601});
        FALLBACK.put("애월", new double[]{33.4630, 126.3100});
        FALLBACK.put("한림", new double[]{33.4120, 126.2600});
        FALLBACK.put("협재", new double[]{33.3940, 126.2390});
        FALLBACK.put("성산", new double[]{33.4580, 126.9420});
        FALLBACK.put("중문", new double[]{33.2490, 126.4120});
        FALLBACK.put("표선", new double[]{33.3260, 126.8320});
        FALLBACK.put("함덕", new double[]{33.5430, 126.6690});
    }

    private final String restApiKey;
    /** (uri, Authorization 헤더) → 응답 본문 */
    private final BiFunction<URI, String, String> http;
    private final JsonMapper mapper = JsonMapper.builder().build();
    private final Map<String, Map<String, Object>> cache = new ConcurrentHashMap<>();

    @Autowired
    public PlaceSearchService(AppProperties props) {
        this(props.kakao() == null ? "" : props.kakao().restApiKey(), defaultHttp());
    }

    PlaceSearchService(String restApiKey, BiFunction<URI, String, String> http) {
        this.restApiKey = restApiKey == null ? "" : restApiKey.trim();
        this.http = http;
    }

    /**
     * @return query, found, (found면) name, address, lat, lng, candidates, source;
     *         제주 밖이면 found=false, outsideJeju=true, outsideName
     */
    public Map<String, Object> geocode(String query) {
        String q = query == null ? "" : query.trim();
        if (q.isEmpty()) return notFound(q, "없음");
        Map<String, Object> hit = cache.get(q);
        if (hit != null) return hit;

        Map<String, Object> out;
        if (restApiKey.isEmpty()) {
            out = fallback(q, "카카오 키 없음");
        } else {
            try {
                out = searchKakao(q);
            } catch (RuntimeException e) {
                log.warn("카카오 장소 검색 실패, 예시 좌표 사용: {}", e.getMessage());
                return fallback(q, "카카오 장소 검색 실패");   // 실패는 캐시하지 않음
            }
        }
        if (cache.size() > MAX_CACHE) cache.clear();
        cache.put(q, out);
        return out;
    }

    Map<String, Object> searchKakao(String q) {
        // 1) 지역 이름 (읍·면·동, 주소)
        JsonNode addr = call(ADDRESS_URL + "?query=" + enc(q) + "&size=10");
        List<JsonNode> jejuAddr = docs(addr).stream().filter(PlaceSearchService::inJeju).toList();
        if (!jejuAddr.isEmpty()) {
            JsonNode top = jejuAddr.getFirst();
            Map<String, Object> out = found(q, top.path("address_name").asString(""), top.path("address_name").asString(""), top);
            out.put("region", "REGION".equals(top.path("address_type").asString("")));
            return out;
        }

        // 2) 장소 이름
        String kw = KEYWORD_URL + "?query=" + enc(q) + "&size=" + CANDIDATES;
        JsonNode inRect = call(kw + "&rect=" + MIN_LNG + "," + MIN_LAT + "," + MAX_LNG + "," + MAX_LAT);
        JsonNode all = call(kw);
        List<JsonNode> jeju = docs(inRect).stream().filter(PlaceSearchService::inJeju).toList();
        List<JsonNode> any = docs(all);
        long jejuTotal = inRect.path("meta").path("total_count").asLong(jeju.size());
        long allTotal = all.path("meta").path("total_count").asLong(any.size());
        boolean topOutside = !any.isEmpty() && !inJeju(any.getFirst());

        if (topOutside && (jeju.isEmpty() || allTotal > jejuTotal * OUTSIDE_RATIO)) {
            Map<String, Object> out = notFound(q, "카카오 장소 검색");
            out.put("outsideJeju", true);
            out.put("outsideName", label(any.getFirst()));
            if (!jeju.isEmpty()) {   // 혹시 제주 안의 같은 이름을 말한 것일 수도 있어 후보로 남김
                out.put("jejuCandidates", jeju.stream().map(PlaceSearchService::label).toList());
            }
            return out;
        }
        if (jeju.isEmpty()) return notFound(q, "카카오 장소 검색");

        JsonNode top = jeju.getFirst();
        Map<String, Object> out = found(q, top.path("place_name").asString(""), address(top), top);
        if (jeju.size() > 1) {
            out.put("candidates", jeju.stream().skip(1).map(PlaceSearchService::label).toList());
        }
        return out;
    }

    private static Map<String, Object> found(String q, String name, String address, JsonNode d) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("query", q);
        out.put("found", true);
        out.put("name", name);
        out.put("address", address);
        out.put("lat", lat(d));
        out.put("lng", lng(d));
        out.put("source", "카카오 장소 검색");
        return out;
    }

    private JsonNode call(String url) {
        String body = http.apply(URI.create(url), "KakaoAK " + restApiKey);
        JsonNode root;
        try {
            root = mapper.readTree(body);
        } catch (RuntimeException e) {
            throw new IllegalStateException("JSON이 아닌 응답: " + body.substring(0, Math.min(200, body.length())));
        }
        if (!root.has("documents")) {   // 예: NotAuthorizedError (카카오맵 사용 설정 꺼짐)
            throw new IllegalStateException(root.path("errorType").asString("") + " " + root.path("message").asString(body));
        }
        return root;
    }

    private static List<JsonNode> docs(JsonNode root) {
        List<JsonNode> list = new ArrayList<>();
        root.path("documents").forEach(list::add);
        return list;
    }

    private static String enc(String q) {
        return URLEncoder.encode(q, StandardCharsets.UTF_8);
    }

    private static double lat(JsonNode d) { return Double.parseDouble(d.path("y").asString()); }
    private static double lng(JsonNode d) { return Double.parseDouble(d.path("x").asString()); }

    static boolean inJeju(JsonNode d) {
        return inJeju(lat(d), lng(d));
    }

    private static String label(JsonNode d) {
        return d.path("place_name").asString("") + " (" + address(d) + ")";
    }

    static boolean inJeju(double lat, double lng) {
        return lat >= MIN_LAT && lat <= MAX_LAT && lng >= MIN_LNG && lng <= MAX_LNG;
    }

    private static String address(JsonNode d) {
        String road = d.path("road_address_name").asString("");
        return road.isBlank() ? d.path("address_name").asString("") : road;
    }

    static Map<String, Object> fallback(String q, String why) {
        for (Map.Entry<String, double[]> e : FALLBACK.entrySet()) {
            if (q.contains(e.getKey())) {
                Map<String, Object> out = new LinkedHashMap<>();
                out.put("query", q);
                out.put("found", true);
                out.put("name", e.getKey());
                out.put("lat", e.getValue()[0]);
                out.put("lng", e.getValue()[1]);
                out.put("approximate", true);
                out.put("source", "예시 좌표 (" + why + ")");
                return out;
            }
        }
        return notFound(q, "예시 좌표 (" + why + ")");
    }

    private static Map<String, Object> notFound(String q, String source) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("query", q);
        out.put("found", false);
        out.put("source", source);
        return out;
    }

    static BiFunction<URI, String, String> defaultHttp() {
        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        return (uri, auth) -> {
            try {
                HttpResponse<String> res = client.send(
                        HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(10)).header("Authorization", auth).GET().build(),
                        HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                if (res.statusCode() != 200) {
                    throw new IllegalStateException("HTTP " + res.statusCode() + " " + res.body());
                }
                return res.body();
            } catch (java.io.IOException e) {
                throw new IllegalStateException("카카오 API 연결 실패: " + e.getMessage(), e);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("카카오 API 호출 중단", e);
            }
        };
    }
}
