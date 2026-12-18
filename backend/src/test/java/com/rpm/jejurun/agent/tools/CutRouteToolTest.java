package com.rpm.jejurun.agent.tools;

import com.rpm.jejurun.config.properties.AppProperties;
import com.rpm.jejurun.config.properties.EstimateProperties;
import com.rpm.jejurun.course.repository.CourseRepository;
import com.rpm.jejurun.course.util.GeoUtils;
import com.rpm.jejurun.weather.service.SunTimesService;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

/** 실제 코스 38개(data/courses.json)로 구간 고르기를 확인 (#17) */
class CutRouteToolTest {

    // 올레 14코스 종점 한림항 도선대합실. 14코스는 저지(내륙) → 월령 → 한림항(해안)
    static final double HALLIM_LAT = 33.418906, HALLIM_LNG = 126.262367;

    static CourseRepository courses;
    static CutRouteTool tool;

    @BeforeAll
    static void setUp() throws Exception {
        AppProperties props = new AppProperties("http://localhost:3000", "../data",
                new AppProperties.Agent("test-model", 1000, 15), 7.0,
                new AppProperties.PublicData(""), new AppProperties.Kakao(""));
        courses = new CourseRepository(props);
        courses.load();
        // 서비스 키가 없으면 천문연구원 대신 계산값을 써서 네트워크 없이 돈다
        tool = new CutRouteTool(courses, props, EstimateProperties.defaults(), new SunTimesService(props));
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> seg(Map<String, Object> input) {
        Map<String, Object> out = (Map<String, Object>) tool.execute(input);
        Map<String, Object> segs = (Map<String, Object>) out.get("segments");
        return (Map<String, Object>) segs.values().iterator().next();
    }

    static double num(Map<String, Object> m, String k) {
        return ((Number) m.get(k)).doubleValue();
    }

    @Test
    void 위치와_풍경_조건이_없으면_시작점부터_정방향() {
        Map<String, Object> s = seg(Map.of("courseIds", List.of("olle-14"), "distanceKm", 5.0));
        assertThat(s.get("direction")).isEqualTo("FORWARD");
        assertThat(num(s, "fromKm")).isZero();
        assertThat(num(s, "distanceKm")).isCloseTo(5.0, within(0.2));
        assertThat(num(s, "coastRatio")).as("저지 쪽은 내륙").isLessThan(0.1);
    }

    @Test
    void preferCoast면_해안_구간을_고른다() {
        Map<String, Object> s = seg(Map.of("courseIds", List.of("olle-14"), "distanceKm", 5.0, "preferCoast", true));
        assertThat(num(s, "coastRatio")).isGreaterThan(0.9);
        assertThat(num(s, "fromKm")).as("월령 이후 해안").isGreaterThan(9.0);
        assertThat(num(s, "distanceKm")).isCloseTo(5.0, within(0.2));
    }

    @Test
    void 코스_끝에서_출발하면_반대_방향으로_넓힌다() {
        Map<String, Object> s = seg(Map.of("courseIds", List.of("olle-14"), "distanceKm", 7.0,
                "startLat", HALLIM_LAT, "startLng", HALLIM_LNG));
        assertThat(s.get("direction")).isEqualTo("REVERSE");
        assertThat(s.get("directionNote")).asString().contains("반대 방향");
        assertThat(num(s, "distanceKm")).isCloseTo(7.0, within(0.2));
        assertThat(num(s, "approachKm")).isLessThan(0.2);
        assertThat(s).doesNotContainKey("shortBy");
    }

    @Test
    void 한림항_왕복_바다_5km() {
        Map<String, Object> s = seg(Map.of("courseIds", List.of("olle-14"), "distanceKm", 5.0,
                "startLat", HALLIM_LAT, "startLng", HALLIM_LNG, "roundTrip", true, "preferCoast", true));
        assertThat(num(s, "distanceKm")).isCloseTo(5.0, within(0.2));
        assertThat(num(s, "coastRatio")).isGreaterThan(0.8);
        assertThat(num(s, "approachKm")).isLessThan(0.5);
        @SuppressWarnings("unchecked") List<double[]> route = (List<double[]>) s.get("route");
        double[] first = route.get(0), last = route.get(route.size() - 1);
        assertThat(GeoUtils.haversineKm(first[0], first[1], last[0], last[1])).as("왕복은 제자리로").isLessThan(0.01);
    }

    @Test
    void 코스보다_길면_줄이지_않고_shortBy() {
        Map<String, Object> s = seg(Map.of("courseIds", List.of("olle-10-1"), "distanceKm", 30.0));
        assertThat(num(s, "shortBy")).isGreaterThan(20);
        assertThat(s.get("shortNote")).asString().contains("이어 붙이는 기능은 없어요");
    }

    @Test
    void 순환_코스도_원하는_거리를_채운다() {
        var start = courses.findById("olle-1-1").orElseThrow().start();
        Map<String, Object> s = seg(Map.of("courseIds", List.of("olle-1-1"), "distanceKm", 8.0,
                "startLat", start.lat(), "startLng", start.lng()));
        assertThat(num(s, "distanceKm")).isCloseTo(8.0, within(0.2));
        assertThat(num(s, "approachKm")).isLessThan(0.3);
    }

    @Test
    void 예상_시간은_오르막과_노면을_반영하고_범위로() {
        // 둘레길(숲길, 오르막 있음)
        Map<String, Object> s = seg(Map.of("courseIds", List.of("dulle-1"), "distanceKm", 5.0));
        double km = num(s, "distanceKm");
        @SuppressWarnings("unchecked") Map<String, Object> basis = (Map<String, Object>) s.get("estimateBasis");
        double expected = (km * 7.0 + num(s, "climbM") / 100 * 8) * num(basis, "surfaceFactor");
        assertThat(num(s, "estMinutes")).isCloseTo(expected, within(1.0));
        assertThat(num(s, "estMinutesMin")).isCloseTo(expected * 0.9, within(1.0));
        assertThat(num(s, "estMinutesMax")).isCloseTo(expected * 1.1, within(1.0));
        assertThat(seg(Map.of("courseIds", List.of("dulle-1"), "distanceKm", 5.0, "walk", true)).get("paceMinPerKm")).isEqualTo(15.0);
    }

    @Test
    void 일몰_전에_마치도록_거리를_줄인다() {
        // 2026-12-17 한림 일몰 약 17:3x. 16:30 출발이면 1시간 남짓
        Map<String, Object> s = seg(Map.of("courseIds", List.of("olle-14"), "distanceKm", 12.0,
                "startLat", HALLIM_LAT, "startLng", HALLIM_LNG, "date", "2026-12-17", "startTime", "16:30"));
        @SuppressWarnings("unchecked") Map<String, Object> limit = (Map<String, Object>) s.get("sunsetLimit");
        assertThat(limit).isNotNull();
        assertThat(num(limit, "maxKm")).isLessThan(12.0);
        assertThat(num(s, "distanceKm")).isCloseTo(num(limit, "maxKm"), within(0.2));
        @SuppressWarnings("unchecked") Map<String, Object> daylight = (Map<String, Object>) s.get("daylight");
        assertThat(num(s, "estMinutesMax")).isLessThanOrEqualTo(num(daylight, "minutesUntilSunset"));
    }

    @Test
    void 일출_전_출발이면_알린다() {
        Map<String, Object> s = seg(Map.of("courseIds", List.of("olle-14"), "distanceKm", 5.0,
                "date", "2026-12-17", "startTime", "07:00"));
        @SuppressWarnings("unchecked") Map<String, Object> daylight = (Map<String, Object>) s.get("daylight");
        assertThat(daylight.get("beforeSunrise")).isEqualTo(true);
        assertThat(daylight.get("note")).asString().contains("일출");
    }

    @Test
    void 오르막은_5m_넘는_변화만_더한다() {
        assertThat(CutRouteTool.elevationGain(List.of(10, 12, 9, 11, 10))).isZero();
        assertThat(CutRouteTool.elevationGain(List.of(10, 20, 15, 30))).isEqualTo(25.0);
    }

    @Test
    void 거리가_0이거나_음수면_구간을_만들지_않고_오류() {   // #19
        for (double km : new double[]{0, -5}) {
            assertThatThrownBy(() -> tool.execute(Map.of("courseIds", List.of("olle-14"), "distanceKm", km,
                    "startLat", HALLIM_LAT, "startLng", HALLIM_LNG))).as(km + "km")
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("distanceKm");
        }
    }

    @Test
    void 아주_짧은_거리도_구간이_된다() {   // #19
        Map<String, Object> s = seg(Map.of("courseIds", List.of("olle-14"), "distanceKm", 0.1));
        assertThat((List<?>) s.get("route")).hasSizeGreaterThanOrEqualTo(2);
        assertThat(num(s, "distanceKm")).isPositive();
    }

    @Test
    void 매우_긴_거리도_코스_전체까지만_주고_왕복은_두_배까지() {   // #19
        double oneWay = num(seg(Map.of("courseIds", List.of("olle-14"), "distanceKm", 1000)), "distanceKm");
        Map<String, Object> round = seg(Map.of("courseIds", List.of("olle-14"), "distanceKm", 1000, "roundTrip", true));
        assertThat(num(round, "distanceKm")).isCloseTo(oneWay * 2, within(0.11));
        assertThat(num(round, "shortBy")).isCloseTo(1000 - oneWay * 2, within(0.2));
    }

    @Test
    void 제주_밖_좌표면_먼_진입_거리를_그대로_알린다() {   // #19
        Map<String, Object> s = seg(Map.of("courseIds", List.of("olle-14"), "distanceKm", 5, "startLat", 37.5665, "startLng", 126.978));
        assertThat(num(s, "approachKm")).isGreaterThan(400);
        assertThat(num(s, "distanceKm")).isCloseTo(5.0, within(0.2));
    }

    @Test
    void 없는_코스는_빼고_코스가_없으면_빈_결과() {   // #19
        assertThat(tool.execute(Map.of("courseIds", List.of("olle-99"), "distanceKm", 5))).isEqualTo(Map.of("segments", Map.of()));
        assertThat(tool.execute(Map.of("courseIds", List.of(), "distanceKm", 5))).isEqualTo(Map.of("segments", Map.of()));
    }

    @Test
    void 구간_출발_도착_이름과_라벨_지나는_경유지를_준다() {   // #78
        Map<String, Object> s = seg(Map.of("courseIds", List.of("olle-15b"), "distanceKm", 5, "startLat", 33.4475, "startLng", 126.3050));
        assertThat(s.get("label")).isEqualTo(s.get("startName") + " → " + s.get("endName"));
        assertThat(s.get("startName")).asString().startsWith("곽지");
        assertThat(s).doesNotContainKey("turnName");

        Map<String, Object> round = seg(Map.of("courseIds", List.of("olle-15b"), "distanceKm", 5, "roundTrip", true));
        assertThat(round.get("startName")).isEqualTo("한림항도선대합실");
        assertThat(round.get("label")).asString().startsWith("한림항도선대합실 ↔ ");
        assertThat(round).doesNotContainKey("endName");
        assertThat(round.get("waypoints")).asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.LIST)
                .contains("대수포구").doesNotContain("곽지해수욕장");

        // 도착점 근처에 이름 있는 곳이 없으면 출발점만
        Map<String, Object> half = seg(Map.of("courseIds", List.of("olle-14"), "distanceKm", 7, "startLat", 33.394, "startLng", 126.239));
        assertThat(half).doesNotContainKey("endName").containsEntry("label", half.get("startName") + " 출발");
    }

    @Test
    void 근처에_이름_있는_곳이_없으면_이름을_지어내지_않는다() {   // #78
        var c = courses.findById("olle-14").orElseThrow();
        double[] p = c.route().get(c.route().size() / 3);   // 저지와 월령 사이 들판
        Map<String, Object> s = seg(Map.of("courseIds", List.of("olle-14"), "distanceKm", 2, "startLat", p[0], "startLng", p[1]));
        assertThat(s).doesNotContainKeys("startName", "label");
    }

    @Test
    void 공유한_구간을_같은_구간으로_다시_연다() {   // #32
        for (boolean roundTrip : new boolean[]{false, true}) {
            Map<String, Object> cut = seg(Map.of("courseIds", List.of("olle-14"), "distanceKm", 5.0,
                    "startLat", HALLIM_LAT, "startLng", HALLIM_LNG, "roundTrip", roundTrip));
            assertThat(cut).containsEntry("direction", "REVERSE");
            Map<String, Object> again = tool.segment(courses.findById("olle-14").orElseThrow(),
                    num(cut, "fromKm"), num(cut, "toKm"), true, roundTrip);
            assertThat(again).containsEntry("direction", "REVERSE").containsEntry("roundTrip", roundTrip)
                    .containsEntry("startName", cut.get("startName"));
            assertThat(num(again, "distanceKm")).isCloseTo(num(cut, "distanceKm"), within(roundTrip ? 0.3 : 0.2));
            double[] a = (double[]) cut.get("start"), b = (double[]) again.get("start");
            assertThat(GeoUtils.haversineKm(a[0], a[1], b[0], b[1])).isLessThan(0.15);
        }
        assertThatThrownBy(() -> tool.segment(courses.findById("olle-14").orElseThrow(), 5, 5, false, false))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> tool.segment(courses.findById("olle-14").orElseThrow(), 900, 999, false, false))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void 출발점은_조금_떨어져도_화장실_근처를_고른다() {   // #78
        int withToilet = 0, n = 0;
        var c = courses.findById("olle-15b").orElseThrow();
        for (double[] t : c.toilets()) {
            Map<String, Object> s = seg(Map.of("courseIds", List.of("olle-15b"), "distanceKm", 3, "startLat", t[0], "startLng", t[1]));
            n++;
            if (s.containsKey("startToiletM")) {
                withToilet++;
                assertThat(num(s, "startToiletM")).isLessThanOrEqualTo(150);
            }
        }
        assertThat(n).isPositive();
        assertThat(withToilet).isEqualTo(n);
        // 위치가 없으면 화장실과 상관없이 코스 시작점부터
        assertThat(num(seg(Map.of("courseIds", List.of("olle-15b"), "distanceKm", 3)), "fromKm")).isZero();
    }
}
