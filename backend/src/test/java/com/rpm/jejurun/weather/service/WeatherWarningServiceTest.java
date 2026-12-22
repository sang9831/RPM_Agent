package com.rpm.jejurun.weather.service;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class WeatherWarningServiceTest {

    private static final Clock CLOCK = Clock.fixed(
            LocalDateTime.of(2026, 12, 16, 9, 0).atZone(WeatherService.KST).toInstant(), WeatherService.KST);
    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    /** 실제 응답과 같은 형식 (warnVar·warnStress·tmFc는 숫자, command·cancel은 문자) */
    private static String item(long tmFc, int seq, String code, String area, int var, int stress, String command, String cancel) {
        return """
                {"allEndTime":0,"areaCode":"%s","areaName":"%s","cancel":"%s","command":"%s","endTime":0,"stnId":"108",
                 "tmFc":%d,"tmSeq":%d,"warnVar":%d,"warnStress":%d,"startTime":%d}"""
                .formatted(code, area, cancel, command, tmFc, seq, var, stress, tmFc);
    }

    private static String body(String... items) {
        return """
                {"response":{"header":{"resultCode":"00","resultMsg":"NORMAL_SERVICE"},
                 "body":{"dataType":"JSON","items":{"item":[%s]},"pageNo":1,"numOfRows":1000,"totalCount":%d}}}"""
                .formatted(String.join(",", items), items.length);
    }

    /**
     * 제주시서부 강풍주의보 발효 중 / 서귀포시동부 호우주의보는 해제됨 / 서귀포시남부 강풍경보는 취소된 특보 /
     * 제주시북부 건조주의보는 러닝 중지 대상 아님 / 제주도서부앞바다 풍랑주의보는 바다 구역 / 다른 지역 강풍
     */
    private static final String SAMPLE = body(
            item(202612160500L, 10, "L1091310", "제주시서부", 1, 0, "1", "0"),
            item(202612150500L, 5, "L1091430", "서귀포시동부", 2, 0, "1", "0"),
            item(202612151700L, 8, "L1091430", "서귀포시동부", 2, 0, "2", "0"),
            item(202612160600L, 11, "L1091420", "서귀포시남부", 1, 1, "1", "1"),
            item(202612160600L, 12, "L1091320", "제주시북부", 4, 0, "1", "0"),
            item(202612160600L, 13, "S1323400", "제주도서부앞바다", 6, 0, "1", "0"),
            item(202612160600L, 14, "L1100100", "다른지역", 1, 0, "1", "0"));

    @Test
    void 구역_종류별_최근_발표로_발효_여부를_정한다() {
        List<WeatherWarningService.Active> active = new WeatherWarningService("k", CLOCK, uri -> SAMPLE).parse(SAMPLE);
        assertThat(active).extracting(WeatherWarningService.Active::label).containsExactly("제주시서부 강풍주의보");
    }

    @Test
    void 실제_응답_60일치를_읽는다() throws IOException {
        String real = resource("kma/pwncd-2026-10-18_2026-12-16.json");
        WeatherWarningService s = new WeatherWarningService("k", CLOCK, uri -> real);
        // 마지막 발표 기준으로는 제주 특보가 모두 해제됨
        assertThat(s.parse(real)).isEmpty();

        // 2026-10-24 00:00까지의 발표만 보면 강풍·호우 특보가 여러 구역에 발효 중 (스크립트로 따로 계산한 값)
        ObjectNode root = (ObjectNode) MAPPER.readTree(real);
        ArrayNode items = (ArrayNode) root.at("/response/body/items/item");
        ArrayNode cut = MAPPER.createArrayNode();
        items.forEach(i -> { if (i.path("tmFc").asLong() <= 202610240000L) cut.add(i); });
        ((ObjectNode) root.at("/response/body/items")).set("item", cut);
        assertThat(s.parse(MAPPER.writeValueAsString(root))).extracting(WeatherWarningService.Active::label).containsExactly(
                "서귀포시남부 강풍주의보", "서귀포시남부 호우주의보", "서귀포시동부 강풍주의보", "서귀포시동부 호우주의보",
                "서귀포시서부 강풍주의보", "서귀포시중산간 강풍주의보", "서귀포시중산간 호우주의보",
                "제주도산지 강풍주의보", "제주도산지 호우주의보", "제주시동부 강풍주의보", "제주시동부 호우주의보",
                "제주시북부 강풍주의보", "제주시서부 강풍주의보", "제주시중산간 강풍주의보", "제주시중산간 호우주의보",
                "추자도 강풍주의보");
    }

    @Test
    void 좌표가_특보_구역이면_warning() {
        List<URI> calls = new ArrayList<>();
        WeatherWarningService s = new WeatherWarningService("k", CLOCK, uri -> { calls.add(uri); return SAMPLE; });

        Map<String, Object> hallim = s.check(33.425, 126.264, null);   // 한림 → 제주시서부
        assertThat(hallim).containsEntry("warning", true).containsEntry("warningType", "제주시서부 강풍주의보")
                .containsEntry("warningChecked", true);

        Map<String, Object> pyoseon = s.check(33.33, 126.83, null);    // 표선 → 서귀포시동부 (호우는 해제)
        assertThat(pyoseon).containsEntry("warning", false).containsEntry("warningType", null);

        assertThat(calls).hasSize(1);   // 15분 캐시
        assertThat(calls.getFirst().getRawQuery())
                .contains("stnId=108", "fromTmFc=20261213", "toTmFc=20261216", "dataType=JSON");
        assertThat(calls.getFirst().getPath()).endsWith("/WthrWrnInfoService/getPwnCd");
    }

    @Test
    void 출발이_24시간_뒤부터면_멈추지_않고_경고를_붙인다() {
        WeatherWarningService s = new WeatherWarningService("k", CLOCK, uri -> SAMPLE);   // 지금은 12-16 09:00

        assertThat(s.check(33.425, 126.264, "2026-12-17T08:59"))
                .containsEntry("warning", true).doesNotContainKey("warningNotice");
        assertThat(s.check(33.425, 126.264, "2026-12-17T09:00"))
                .containsEntry("warning", false).containsEntry("warningType", "제주시서부 강풍주의보")
                .containsEntry("warningNotice", "지금 제주시서부 강풍주의보가 발효 중이에요. 12월 17일 09:00 출발로 보고 추천했으니, 출발 전에 해제됐는지 꼭 확인해 주세요.");
        assertThat(s.check(33.33, 126.83, "2026-12-18T07:00"))   // 특보가 없는 구역
                .containsEntry("warning", false).doesNotContainKey("warningNotice");
    }

    @Test
    void 특보가_없거나_조회_실패면_추천을_막지_않는다() {
        String noData = "{\"response\":{\"header\":{\"resultCode\":\"03\",\"resultMsg\":\"NO_DATA\"}}}";
        assertThat(new WeatherWarningService("k", CLOCK, uri -> noData).check(33.5, 126.5, null))
                .containsEntry("warning", false).containsEntry("warningChecked", true);

        String keyError = "{\"OpenAPI_ServiceResponse\":{\"cmmMsgHeader\":{\"errMsg\":\"SERVICE_KEY_IS_NOT_REGISTERED_ERROR\"}}}";
        assertThat(new WeatherWarningService("k", CLOCK, uri -> keyError).check(33.5, 126.5, null))
                .containsEntry("warning", false).containsEntry("warningChecked", false).containsEntry("warningMessage", WeatherWarningService.CHECK_FAILED);

        assertThat(new WeatherWarningService("", CLOCK, uri -> { throw new AssertionError(); }).check(33.5, 126.5, null))
                .containsEntry("warningChecked", false);
    }

    @Test
    void 좌표를_특보구역으로_나눈다() {
        assertThat(WeatherWarningService.zonesOf(33.4996, 126.5312)).containsExactly("제주시북부");      // 제주시청
        assertThat(WeatherWarningService.zonesOf(33.425, 126.264)).containsExactly("제주시서부");        // 한림
        assertThat(WeatherWarningService.zonesOf(33.525, 126.86)).containsExactly("제주시동부");         // 구좌 세화
        assertThat(WeatherWarningService.zonesOf(33.2541, 126.5601)).containsExactly("서귀포시남부");    // 서귀포시청
        assertThat(WeatherWarningService.zonesOf(33.22, 126.25)).containsExactly("서귀포시서부");        // 대정
        assertThat(WeatherWarningService.zonesOf(33.33, 126.83)).containsExactly("서귀포시동부");        // 표선
        assertThat(WeatherWarningService.zonesOf(33.96, 126.30)).containsExactly("추자도");
        assertThat(WeatherWarningService.zonesOf(33.37, 126.53)).contains("제주도산지");               // 한라산 근처
        assertThat(WeatherWarningService.zonesOf(33.30, 126.17))                                      // 고산: 시 경계 근처라 양쪽
                .contains("제주시서부", "서귀포시서부");
    }

    private static String resource(String path) throws IOException {
        try (InputStream in = WeatherWarningServiceTest.class.getClassLoader().getResourceAsStream(path)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
