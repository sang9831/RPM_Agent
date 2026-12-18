package com.rpm.jejurun.weather.service;

import org.junit.jupiter.api.Test;

import java.net.URI;
import java.time.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class WeatherServiceTest {

    /** 2026-12-16 06:00 KST */
    private static final Clock CLOCK = Clock.fixed(
            LocalDateTime.of(2026, 12, 16, 6, 0).atZone(WeatherService.KST).toInstant(), WeatherService.KST);

    private static String item(String date, String time, String cat, String value) {
        return """
                {"baseDate":"20261216","baseTime":"0500","category":"%s","fcstDate":"%s","fcstTime":"%s","fcstValue":"%s","nx":53,"ny":38}"""
                .formatted(cat, date, time, value);
    }

    private static String body(List<String> items) {
        return """
                {"response":{"header":{"resultCode":"00","resultMsg":"NORMAL_SERVICE"},
                 "body":{"dataType":"JSON","items":{"item":[%s]},"pageNo":1,"numOfRows":2000,"totalCount":%d}}}"""
                .formatted(String.join(",", items), items.size());
    }

    private static final String SAMPLE = body(List.of(
            item("20261216", "0700", "TMP", "5"), item("20261216", "0700", "WSD", "6.2"),
            item("20261216", "0700", "POP", "20"), item("20261216", "0700", "SKY", "3"), item("20261216", "0700", "PTY", "0"),
            item("20261216", "0800", "TMP", "6"), item("20261216", "0800", "WSD", "9.4"),
            item("20261216", "0800", "POP", "60"), item("20261216", "0800", "SKY", "4"), item("20261216", "0800", "PTY", "1")));

    @Test
    void 발표_시각은_10분_지연을_두고_3시간마다() {
        assertThat(WeatherService.baseTime(LocalDateTime.of(2026, 12, 16, 6, 0))).isEqualTo(LocalDateTime.of(2026, 12, 16, 5, 0));
        assertThat(WeatherService.baseTime(LocalDateTime.of(2026, 12, 16, 5, 9))).isEqualTo(LocalDateTime.of(2026, 12, 16, 2, 0));
        assertThat(WeatherService.baseTime(LocalDateTime.of(2026, 12, 16, 5, 10))).isEqualTo(LocalDateTime.of(2026, 12, 16, 5, 0));
        assertThat(WeatherService.baseTime(LocalDateTime.of(2026, 12, 16, 2, 5))).isEqualTo(LocalDateTime.of(2026, 12, 15, 23, 0));
        assertThat(WeatherService.baseTime(LocalDateTime.of(2026, 12, 16, 23, 59))).isEqualTo(LocalDateTime.of(2026, 12, 16, 23, 0));
    }

    @Test
    void 요청_시각에_가장_가까운_예보를_고른다() {
        List<URI> calls = new ArrayList<>();
        WeatherService ws = new WeatherService("a+b/c==", CLOCK, uri -> { calls.add(uri); return SAMPLE; });

        Map<String, Object> w = ws.forecast(33.4996, 126.5312, "2026-12-16T07:10");
        assertThat(w).containsEntry("forecastAvailable", true).containsEntry("datetime", "2026-12-16T07:00")
                .containsEntry("sky", "구름많음").containsEntry("tempC", 5.0).containsEntry("windMs", 6.2)
                .containsEntry("rainProb", 20).containsEntry("warning", false).doesNotContainKey("sampleData");

        Map<String, Object> rain = ws.forecast(33.4996, 126.5312, "2026-12-16T08:00");
        assertThat(rain).containsEntry("sky", "비").containsEntry("rainProb", 60);

        // 같은 격자·발표 시각은 캐시 (1번만 호출)
        assertThat(calls).hasSize(1);
        String q = calls.getFirst().getRawQuery();
        assertThat(q).contains("serviceKey=a%2Bb%2Fc%3D%3D", "base_date=20261216", "base_time=0500", "nx=53", "ny=38", "dataType=JSON");
    }

    @Test
    void 예보_범위를_넘으면_예보_없음() {
        WeatherService ws = new WeatherService("key", CLOCK, uri -> SAMPLE);
        assertThat(ws.forecast(33.5, 126.53, "2026-12-20T07:00"))
                .containsEntry("forecastAvailable", false).containsEntry("message", "아직 예보가 없어요");
    }

    @Test
    void 키가_없거나_오류면_예보_없음으로_답한다() {
        WeatherService noKey = new WeatherService("", CLOCK, uri -> { throw new AssertionError("호출하면 안 됨"); });
        assertThat(noKey.forecast(33.5, 126.53, null)).containsEntry("forecastAvailable", false);

        String xmlError = "<OpenAPI_ServiceResponse><cmmMsgHeader><returnReasonCode>30</returnReasonCode></cmmMsgHeader></OpenAPI_ServiceResponse>";
        WeatherService bad = new WeatherService("key", CLOCK, uri -> xmlError);
        assertThat(bad.forecast(33.5, 126.53, null)).containsEntry("forecastAvailable", false);

        WeatherService noData = new WeatherService("key", CLOCK,
                uri -> "{\"response\":{\"header\":{\"resultCode\":\"03\",\"resultMsg\":\"NO_DATA\"}}}");
        assertThat(noData.forecast(33.5, 126.53, null)).containsEntry("forecastAvailable", false);
    }

    @Test
    void Encoding_키는_다시_인코딩하지_않는다() {
        WeatherService ws = new WeatherService("a%2Bb%3D%3D", CLOCK, uri -> SAMPLE);
        assertThat(ws.uri(new int[]{53, 38}, LocalDateTime.of(2026, 12, 16, 5, 0)).getRawQuery())
                .startsWith("serviceKey=a%2Bb%3D%3D&");
    }
}
