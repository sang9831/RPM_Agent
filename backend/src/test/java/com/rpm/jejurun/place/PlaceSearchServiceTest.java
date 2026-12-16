package com.rpm.jejurun.place;

import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.assertj.core.api.InstanceOfAssertFactories;

import static org.assertj.core.api.Assertions.assertThat;

class PlaceSearchServiceTest {

    /** 카카오 키워드 검색 응답 형식 (x=경도, y=위도 문자열). 값은 형식 확인용 */
    private static String docs(String... docs) {
        return """
                {"documents":[%s],"meta":{"is_end":true,"pageable_count":%d,"total_count":%d}}"""
                .formatted(String.join(",", docs), docs.length, docs.length);
    }

    private static String doc(String name, String road, String addr, double lat, double lng) {
        return """
                {"address_name":"%s","category_group_code":"","category_name":"여행 > 관광,명소","distance":"","id":"1",
                 "phone":"","place_name":"%s","place_url":"","road_address_name":"%s","x":"%s","y":"%s"}"""
                .formatted(addr, name, road, lng, lat);
    }

    private static String query(URI uri) {
        return URLDecoder.decode(uri.getRawQuery(), StandardCharsets.UTF_8);
    }

    @Test
    void 제주_범위로_찾아_상위_1개와_후보를_준다() {
        List<URI> calls = new ArrayList<>();
        List<String> auths = new ArrayList<>();
        String body = docs(
                doc("협재해수욕장", "", "제주특별자치도 제주시 한림읍 협재리 2497-1", 33.394, 126.239),
                doc("협재해수욕장 주차장", "제주특별자치도 제주시 한림읍 한림로 329-10", "", 33.393, 126.240));
        PlaceSearchService s = new PlaceSearchService("rest-key", (uri, auth) -> { calls.add(uri); auths.add(auth); return body; });

        Map<String, Object> r = s.geocode("협재해수욕장");
        assertThat(r).containsEntry("found", true).containsEntry("name", "협재해수욕장")
                .containsEntry("lat", 33.394).containsEntry("lng", 126.239)
                .containsEntry("address", "제주특별자치도 제주시 한림읍 협재리 2497-1")
                .containsEntry("source", "카카오 장소 검색");
        assertThat(r.get("candidates")).asInstanceOf(InstanceOfAssertFactories.LIST)
                .containsExactly("협재해수욕장 주차장 (제주특별자치도 제주시 한림읍 한림로 329-10)");

        s.geocode("협재해수욕장");   // 캐시
        assertThat(calls).hasSize(1);
        assertThat(auths).containsExactly("KakaoAK rest-key");
        assertThat(calls.getFirst().getPath()).isEqualTo("/v2/local/search/keyword.json");
        assertThat(query(calls.getFirst())).contains("query=협재해수욕장", "rect=126.0,33.0,127.0,34.05", "size=5");
    }

    @Test
    void 제주에_없고_제주_밖에서_나오면_outsideJeju() {
        List<URI> calls = new ArrayList<>();
        PlaceSearchService s = new PlaceSearchService("k", (uri, auth) -> {
            calls.add(uri);
            return uri.getRawQuery().contains("rect=") ? docs()
                    : docs(doc("해운대해수욕장", "", "부산 해운대구 우동", 35.1587, 129.1604));
        });
        Map<String, Object> r = s.geocode("해운대");
        assertThat(r).containsEntry("found", false).containsEntry("outsideJeju", true)
                .containsEntry("outsideName", "해운대해수욕장 (부산 해운대구 우동)");
        assertThat(calls).hasSize(2);
        assertThat(query(calls.get(1))).doesNotContain("rect=");
    }

    @Test
    void 어디에도_없으면_found_false() {
        PlaceSearchService s = new PlaceSearchService("k", (uri, auth) -> docs());
        assertThat(s.geocode("없는장소이름")).containsEntry("found", false).doesNotContainKey("outsideJeju");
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
            throw new IllegalStateException("HTTP 401 {\"errorType\":\"AccessDeniedError\"}");
        });
        assertThat(failing.geocode("성산일출봉")).containsEntry("name", "성산")
                .containsEntry("source", "예시 좌표 (카카오 장소 검색 실패)");
        failing.geocode("성산일출봉");
        assertThat(n[0]).isEqualTo(2);   // 실패는 캐시하지 않음

        PlaceSearchService errorBody = new PlaceSearchService("k", (uri, auth) -> "{\"errorType\":\"AccessDeniedError\",\"message\":\"cannot find appKey\"}");
        assertThat(errorBody.geocode("중문")).containsEntry("approximate", true);
    }
}
