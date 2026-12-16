package com.rpm.jejurun.place;

import org.assertj.core.api.InstanceOfAssertFactories;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;

import static org.assertj.core.api.Assertions.assertThat;

/** 실제 카카오 응답(2026-12-16 조회)을 src/test/resources/kakao에 두고 씀 */
class PlaceSearchServiceTest {

    private static String resource(String name) {
        try (InputStream in = PlaceSearchServiceTest.class.getClassLoader().getResourceAsStream("kakao/" + name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String query(URI uri) {
        return URLDecoder.decode(uri.getRawQuery(), StandardCharsets.UTF_8);
    }

    /** 요청 주소·검색어로 실제 응답 파일을 고름 */
    private static BiFunction<URI, String, String> kakao(List<URI> calls) {
        return (uri, auth) -> {
            calls.add(uri);
            assertThat(auth).isEqualTo("KakaoAK rest-key");
            String q = query(uri);
            boolean address = uri.getPath().endsWith("/address.json"), rect = q.contains("rect=");
            if (q.contains("query=애월")) return resource("address-aewol.json");
            if (q.contains("query=성산")) return resource("address-seongsan.json");
            if (q.contains("query=협재해수욕장")) {
                return resource(address ? "address-empty.json" : rect ? "keyword-hyeopjae-jeju.json" : "keyword-hyeopjae-all.json");
            }
            if (q.contains("query=해운대")) {
                return resource(address ? "address-haeundae.json" : rect ? "keyword-haeundae-jeju.json" : "keyword-haeundae-all.json");
            }
            return resource(address ? "address-empty.json" : "keyword-empty.json");
        };
    }

    @Test
    void 지역_이름은_읍면동_중심_좌표() {
        List<URI> calls = new ArrayList<>();
        PlaceSearchService s = new PlaceSearchService("rest-key", kakao(calls));

        // 키워드 검색이면 "올레길 16코스" 시작점이 먼저 나오는 경우
        assertThat(s.geocode("애월")).containsEntry("found", true).containsEntry("region", true)
                .containsEntry("name", "제주특별자치도 제주시 애월읍");
        // 서울 성산동 등 다른 지역이 먼저 나와도 제주 성산읍을 고름
        assertThat(s.geocode("성산")).containsEntry("name", "제주특별자치도 서귀포시 성산읍");
        assertThat(calls).hasSize(2);
        assertThat(calls.getFirst().getPath()).isEqualTo("/v2/local/search/address.json");
    }

    @Test
    void 장소_이름은_제주_상위_1개와_후보() {
        List<URI> calls = new ArrayList<>();
        PlaceSearchService s = new PlaceSearchService("rest-key", kakao(calls));

        Map<String, Object> r = s.geocode("협재해수욕장");
        assertThat(r).containsEntry("found", true).containsEntry("name", "협재해수욕장")
                .containsEntry("address", "제주특별자치도 제주시 한림읍 협재리")
                .containsEntry("source", "카카오 장소 검색");
        assertThat((double) r.get("lat")).isBetween(33.39, 33.40);
        assertThat((double) r.get("lng")).isBetween(126.23, 126.25);
        assertThat(r.get("candidates")).asInstanceOf(InstanceOfAssertFactories.LIST).hasSize(4)
                .first().asString().startsWith("협재해수욕장 1주차장");

        s.geocode("협재해수욕장");   // 캐시
        assertThat(calls).hasSize(3);   // 주소 1 + 키워드(제주, 전국) 2
        assertThat(query(calls.get(1))).contains("rect=126.0,33.0,127.0,34.05", "size=5");
        assertThat(query(calls.get(2))).doesNotContain("rect=");
    }

    @Test
    void 전국_결과가_훨씬_많고_1위가_제주_밖이면_outsideJeju() {
        // 제주 범위로는 "해운대양곱창" 등 4건, 전국은 해운대해수욕장 등 28,484건
        Map<String, Object> r = new PlaceSearchService("rest-key", kakao(new ArrayList<>())).geocode("해운대");
        assertThat(r).containsEntry("found", false).containsEntry("outsideJeju", true)
                .containsEntry("outsideName", "해운대해수욕장 (부산 해운대구 우동)");
        assertThat(r.get("jejuCandidates")).asInstanceOf(InstanceOfAssertFactories.LIST).hasSize(4);
    }

    @Test
    void 어디에도_없으면_found_false() {
        assertThat(new PlaceSearchService("rest-key", kakao(new ArrayList<>())).geocode("없는장소이름xyz"))
                .containsEntry("found", false).doesNotContainKey("outsideJeju");
    }

    @Test
    void 키가_없거나_실패하면_예시_좌표() {
        PlaceSearchService noKey = new PlaceSearchService("", (uri, auth) -> { throw new AssertionError("호출하면 안 됨"); });
        assertThat(noKey.geocode("애월 근처 숙소")).containsEntry("found", true).containsEntry("name", "애월")
                .containsEntry("approximate", true);
        assertThat(noKey.geocode("오사카")).containsEntry("found", false);

        int[] n = {0};
        PlaceSearchService failing = new PlaceSearchService("k", (uri, auth) -> {
            n[0]++;
            throw new IllegalStateException("HTTP 401");
        });
        assertThat(failing.geocode("성산일출봉")).containsEntry("name", "성산")
                .containsEntry("source", "예시 좌표 (카카오 장소 검색 실패)");
        failing.geocode("성산일출봉");
        assertThat(n[0]).isEqualTo(2);   // 실패는 캐시하지 않음

        // 실제로 받은 오류: 앱의 카카오맵 사용 설정이 꺼져 있을 때 (HTTP 403)
        String disabled = "{\"errorType\":\"NotAuthorizedError\",\"message\":\"App(test) disabled OPEN_MAP_AND_LOCAL service.\"}";
        assertThat(new PlaceSearchService("k", (uri, auth) -> disabled).geocode("중문"))
                .containsEntry("approximate", true);
    }
}
