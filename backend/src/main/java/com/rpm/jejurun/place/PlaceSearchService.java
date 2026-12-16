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
 * 장소 이름 → 좌표 (#13). 카카오 로컬 키워드 검색을 서버에서만 부릅니다 (REST 키는 화면에 나가지 않음).
 *  1) 제주 범위(rect)로 검색 → 있으면 상위 1개 + 후보 이름
 *  2) 없으면 범위 없이 다시 검색 → 제주 밖에서 나오면 outsideJeju=true
 *  3) 키가 없거나 호출에 실패하면 자주 나오는 제주 지역 이름 몇 개만 예시 좌표로 답함
 */
@Service
public class PlaceSearchService {

    private static final Logger log = LoggerFactory.getLogger(PlaceSearchService.class);

    static final String KEYWORD_URL = "https://dapi.kakao.com/v2/local/search/keyword.json";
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
        List<JsonNode> jeju = search(q, true);
        if (!jeju.isEmpty()) {
            JsonNode top = jeju.getFirst();
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("query", q);
            out.put("found", true);
            out.put("name", top.path("place_name").asString(""));
            out.put("address", address(top));
            out.put("lat", Double.parseDouble(top.path("y").asString()));
            out.put("lng", Double.parseDouble(top.path("x").asString()));
            if (jeju.size() > 1) {
                out.put("candidates", jeju.stream().skip(1)
                        .map(d -> d.path("place_name").asString("") + " (" + address(d) + ")").toList());
            }
            out.put("source", "카카오 장소 검색");
            return out;
        }
        // 제주 안에 없음 → 제주 밖 장소인지 확인
        List<JsonNode> any = search(q, false);
        Map<String, Object> out = notFound(q, "카카오 장소 검색");
        for (JsonNode d : any) {
            double lat = Double.parseDouble(d.path("y").asString()), lng = Double.parseDouble(d.path("x").asString());
            if (!inJeju(lat, lng)) {
                out.put("outsideJeju", true);
                out.put("outsideName", d.path("place_name").asString("") + " (" + address(d) + ")");
                break;
            }
        }
        return out;
    }

    private List<JsonNode> search(String q, boolean jejuOnly) {
        String url = KEYWORD_URL + "?query=" + URLEncoder.encode(q, StandardCharsets.UTF_8) + "&size=" + CANDIDATES
                + (jejuOnly ? "&rect=" + MIN_LNG + "," + MIN_LAT + "," + MAX_LNG + "," + MAX_LAT : "");
        String body = http.apply(URI.create(url), "KakaoAK " + restApiKey);
        JsonNode root;
        try {
            root = mapper.readTree(body);
        } catch (RuntimeException e) {
            throw new IllegalStateException("JSON이 아닌 응답: " + body.substring(0, Math.min(200, body.length())));
        }
        if (!root.has("documents")) {
            throw new IllegalStateException("documents 없음: " + root.path("message").asString(body));
        }
        List<JsonNode> docs = new ArrayList<>();
        root.path("documents").forEach(docs::add);
        if (jejuOnly) {   // rect는 사각형이라 혹시 모를 바깥 결과를 한 번 더 거름
            docs.removeIf(d -> !inJeju(Double.parseDouble(d.path("y").asString()), Double.parseDouble(d.path("x").asString())));
        }
        return docs;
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
