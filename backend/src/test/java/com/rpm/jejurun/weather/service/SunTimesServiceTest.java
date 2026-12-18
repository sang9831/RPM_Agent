package com.rpm.jejurun.weather.service;

import org.junit.jupiter.api.Test;

import java.net.URI;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class SunTimesServiceTest {

    private static final Clock CLOCK = Clock.fixed(
            LocalDateTime.of(2026, 12, 16, 9, 0).atZone(WeatherService.KST).toInstant(), WeatherService.KST);

    /** 실제 천문연구원 응답 (2026-12-16 제주시청 좌표로 조회). 값 뒤에 공백이 붙고, 가장 가까운 관측 지점 값이 옴 */
    private static final String KASI = """
            {"response":{"header":{"resultCode":"00","resultMsg":"NORMAL SERVICE."},"body":{"items":{"item":{
             "aste":"1857  ","astm":"0602  ","civile":"1755  ","civilm":"0703  ","latitude":3330,"latitudeNum":"33.5000000",
             "location":"제주","locdate":20261216,"longitude":12632,"longitudeNum":"126.5333330","moonrise":"1159  ",
             "moonset":"2355  ","moontransit":"1753  ","naute":"1826  ","nautm":"0632  ","sunrise":"0731  ","sunset":"1728  ",
             "suntransit":122919}},"numOfRows":10,"pageNo":1,"totalCount":1}}}""";

    private static int minutes(Object hhmm) {
        LocalTime t = LocalTime.parse(hhmm.toString());
        return t.getHour() * 60 + t.getMinute();
    }

    @Test
    void 천문연구원_응답을_읽고_날짜_위치별로_캐시한다() {
        List<URI> calls = new ArrayList<>();
        SunTimesService s = new SunTimesService("a+b==", CLOCK, uri -> { calls.add(uri); return KASI; });

        Map<String, Object> r = s.sunTimes("2026-12-16", 33.42, 126.26);
        assertThat(r).containsEntry("sunrise", "07:31").containsEntry("sunset", "17:28")
                .containsEntry("civilDusk", "17:55").containsEntry("source", "한국천문연구원");

        s.sunTimes("2026-12-16", 33.41, 126.27);   // 0.1도 안 → 캐시
        assertThat(calls).hasSize(1);
        assertThat(calls.getFirst().getRawQuery()).contains("serviceKey=a%2Bb%3D%3D", "locdate=20261216",
                "latitude=33.4200", "longitude=126.2600", "dnYn=Y", "_type=json");
    }

    @Test
    void 키가_없거나_실패하면_계산값으로_답한다() {
        SunTimesService noKey = new SunTimesService("", CLOCK, uri -> { throw new AssertionError("호출하면 안 됨"); });
        assertThat(noKey.sunTimes(null, null, null))
                .containsEntry("date", "2026-12-16").containsEntry("source", "천문 계산");

        String keyError = "{\"OpenAPI_ServiceResponse\":{\"cmmMsgHeader\":{\"errMsg\":\"SERVICE_KEY_IS_NOT_REGISTERED_ERROR\"}}}";
        Map<String, Object> r = new SunTimesService("k", CLOCK, uri -> keyError).sunTimes("2026-12-16", null, null);
        assertThat(r).containsEntry("source", "천문 계산").containsKeys("sunrise", "sunset");
    }

    /** 천문연구원 실제 값(2026-12-16 조회)과 계산값 비교: 날짜·지점 5곳 모두 1분 안이었음 */
    @Test
    void 계산값은_천문연구원_제주_값과_2분_안() {
        record Case(LocalDate date, double lat, double lng, String rise, String set) {}
        List<Case> cases = List.of(
                new Case(LocalDate.of(2026, 12, 16), 33.4996, 126.5312, "07:31", "17:28"),   // 제주
                new Case(LocalDate.of(2026, 3, 21), 33.4996, 126.5312, "06:37", "18:46"),    // 제주 춘분
                new Case(LocalDate.of(2026, 6, 21), 33.2541, 126.5601, "05:25", "19:46"),    // 서귀포 하지
                new Case(LocalDate.of(2026, 12, 16), 33.96, 126.30, "07:33", "17:27"));      // 추자도
        for (Case c : cases) {
            Map<String, Object> r = SunTimesService.calculate(c.date(), c.lat(), c.lng());
            assertThat(Math.abs(minutes(r.get("sunrise")) - minutes(c.rise()))).as(c + " 일출").isLessThanOrEqualTo(2);
            assertThat(Math.abs(minutes(r.get("sunset")) - minutes(c.set()))).as(c + " 일몰").isLessThanOrEqualTo(2);
        }
    }

    @Test
    void 계산값은_서울_하지_동지_공표값과_2분_안() {
        // 서울(37.5665, 126.978) 하지 05:11 / 19:57, 동지 07:43 / 17:17
        Map<String, Object> summer = SunTimesService.calculate(LocalDate.of(2026, 6, 21), 37.5665, 126.978);
        assertThat(minutes(summer.get("sunrise"))).isBetween(5 * 60 + 9, 5 * 60 + 13);
        assertThat(minutes(summer.get("sunset"))).isBetween(19 * 60 + 55, 19 * 60 + 59);
        Map<String, Object> winter = SunTimesService.calculate(LocalDate.of(2026, 12, 22), 37.5665, 126.978);
        assertThat(minutes(winter.get("sunrise"))).isBetween(7 * 60 + 41, 7 * 60 + 45);
        assertThat(minutes(winter.get("sunset"))).isBetween(17 * 60 + 15, 17 * 60 + 19);
    }

    @Test
    void 시각_문자열을_HH_mm로() {
        assertThat(SunTimesService.hhmm("1729  ")).isEqualTo("17:29");
        assertThat(SunTimesService.hhmm("734")).isEqualTo("07:34");
        assertThat(SunTimesService.hhmm("-")).isNull();
    }
}
