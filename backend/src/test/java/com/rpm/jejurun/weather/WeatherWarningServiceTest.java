package com.rpm.jejurun.weather;

import org.junit.jupiter.api.Test;

import java.net.URI;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class WeatherWarningServiceTest {

    private static final Clock CLOCK = Clock.fixed(
            LocalDateTime.of(2026, 12, 16, 9, 0).atZone(WeatherService.KST).toInstant(), WeatherService.KST);

    private static String item(String tmFc, int seq, String area, String var, String stress, String command, String cancel) {
        return """
                {"stnId":184,"tmFc":%s,"tmSeq":%d,"areaCode":"L109XXXX","areaName":"%s","warnVar":%s,"warnStress":%s,
                 "command":%s,"startTime":%s,"endTime":0,"allEndTime":0,"cancel":%s}"""
                .formatted(tmFc, seq, area, var, stress, command, tmFc, cancel);
    }

    private static String body(String... items) {
        return """
                {"response":{"header":{"resultCode":"00","resultMsg":"NORMAL_SERVICE"},
                 "body":{"dataType":"JSON","items":{"item":[%s]},"pageNo":1,"numOfRows":500,"totalCount":%d}}}"""
                .formatted(String.join(",", items), items.length);
    }

    /** 서부 강풍주의보 발효 중, 동부 호우주의보는 해제됨, 남부 강풍경보는 취소된 특보, 북부 건조주의보는 러닝 중지 대상 아님 */
    private static final String SAMPLE = body(
            item("202612160500", 10, "제주도서부", "1", "0", "1", "0"),
            item("202612150500", 5, "제주도동부", "2", "0", "1", "0"),
            item("202612151700", 8, "제주도동부", "2", "0", "2", "0"),
            item("202612160600", 11, "제주도남부", "1", "1", "1", "1"),
            item("202612160600", 12, "제주도북부", "4", "0", "1", "0"));

    @Test
    void 구역_종류별_최근_발표로_발효_여부를_정한다() {
        List<WeatherWarningService.Active> active = new WeatherWarningService("k", CLOCK, uri -> SAMPLE).parse(SAMPLE);
        assertThat(active).extracting(WeatherWarningService.Active::label).containsExactly("제주도서부 강풍주의보");
    }

    @Test
    void 좌표가_특보_구역이면_warning() {
        List<URI> calls = new ArrayList<>();
        WeatherWarningService s = new WeatherWarningService("k", CLOCK, uri -> { calls.add(uri); return SAMPLE; });

        Map<String, Object> hallim = s.check(33.425, 126.264);   // 한림 → 서부
        assertThat(hallim).containsEntry("warning", true).containsEntry("warningType", "제주도서부 강풍주의보")
                .containsEntry("warningChecked", true);

        Map<String, Object> seongsan = s.check(33.46, 126.93);   // 성산 → 동부 (호우는 해제)
        assertThat(seongsan).containsEntry("warning", false).containsEntry("warningType", null);

        assertThat(calls).hasSize(1);   // 15분 캐시
        assertThat(calls.getFirst().getRawQuery())
                .contains("stnId=184", "fromTmFc=20261213", "toTmFc=20261216", "dataType=JSON");
        assertThat(calls.getFirst().getPath()).endsWith("/WthrWrnInfoService/getPwnCd");
    }

    @Test
    void 특보가_없거나_조회_실패면_추천을_막지_않는다() {
        String noData = "{\"response\":{\"header\":{\"resultCode\":\"03\",\"resultMsg\":\"NO_DATA\"}}}";
        assertThat(new WeatherWarningService("k", CLOCK, uri -> noData).check(33.5, 126.5))
                .containsEntry("warning", false).containsEntry("warningChecked", true);

        String keyError = "{\"OpenAPI_ServiceResponse\":{\"cmmMsgHeader\":{\"errMsg\":\"SERVICE_KEY_IS_NOT_REGISTERED_ERROR\"}}}";
        assertThat(new WeatherWarningService("k", CLOCK, uri -> keyError).check(33.5, 126.5))
                .containsEntry("warning", false).containsEntry("warningChecked", false);

        assertThat(new WeatherWarningService("", CLOCK, uri -> { throw new AssertionError(); }).check(33.5, 126.5))
                .containsEntry("warningChecked", false);
    }

    @Test
    void 좌표를_특보구역으로_나눈다() {
        assertThat(WeatherWarningService.zonesOf(33.4996, 126.5312)).containsExactly("제주도북부");   // 제주시청
        assertThat(WeatherWarningService.zonesOf(33.2541, 126.5601)).containsExactly("제주도남부");   // 서귀포시청
        assertThat(WeatherWarningService.zonesOf(33.425, 126.264)).containsExactly("제주도서부");     // 한림
        assertThat(WeatherWarningService.zonesOf(33.46, 126.93)).containsExactly("제주도동부");       // 성산
        assertThat(WeatherWarningService.zonesOf(33.96, 126.30)).containsExactly("추자도");
        assertThat(WeatherWarningService.zonesOf(33.37, 126.53)).containsExactly("제주도북부", "제주도산지"); // 한라산 근처
    }
}
