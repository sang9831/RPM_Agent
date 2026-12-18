package com.rpm.jejurun.agent.tools;

import com.rpm.jejurun.config.properties.AppProperties;
import com.rpm.jejurun.config.properties.EstimateProperties;
import com.rpm.jejurun.course.repository.CourseRepository;
import com.rpm.jejurun.rpm.RpmDataRepository;
import com.rpm.jejurun.rpm.RpmDataRepository.Station;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 전달·회수 장소와 시간 규칙 (#18). 올레 15-B: 한림항도선대합실 → 고내포구 */
class DraftGearDropToolTest {

    static DraftGearDropTool tool;
    static CutRouteTool cut;
    static Station station;

    @BeforeAll
    static void setUp() throws Exception {
        AppProperties props = new AppProperties(null, "../data", null, 7.0, null, null);
        CourseRepository courses = new CourseRepository(props);
        courses.load();
        RpmDataRepository rpm = new RpmDataRepository(props);
        rpm.load();
        station = rpm.stations().getFirst();
        tool = new DraftGearDropTool(courses, rpm, EstimateProperties.defaults());
        cut = new CutRouteTool(courses, props);
    }

    /** 07:00 출발, 러닝 60분 */
    @SuppressWarnings("unchecked")
    static Map<String, Object> draft(Object... kv) {
        Map<String, Object> in = new HashMap<>(Map.of("courseId", "olle-15b", "startTime", "2026-12-18T07:00", "runMinutes", 60));
        for (int i = 0; i < kv.length; i += 2) in.put((String) kv[i], kv[i + 1]);
        return (Map<String, Object>) tool.execute(in);
    }

    static void check(Map<String, Object> d, String delivery, String deliveryAt, String pickup, String pickupAt) {
        assertThat(d).containsEntry("deliveryPlace", delivery).containsEntry("deliveryAt", "2026-12-18T" + deliveryAt)
                .containsEntry("pickupPlace", pickup).containsEntry("pickupAt", "2026-12-18T" + pickupAt);
    }

    static final Object[] MID = {"startLat", 33.44, "startLng", 126.28, "endLat", 33.45, "endLng", 126.30};

    static Object[] mid(Object... more) {
        Object[] all = new Object[MID.length + more.length];
        System.arraycopy(MID, 0, all, 0, MID.length);
        System.arraycopy(more, 0, all, MID.length, more.length);
        return all;
    }

    @Test
    void 좌표가_없으면_코스_전체_시작과_종료() {
        Map<String, Object> d = draft();
        check(d, "한림항도선대합실", "07:00", "고내포구. 제주올레공식안내소", "08:30");
        assertThat(d).doesNotContainKeys("confirm", "deliveryOptions").containsEntry("status", "DRAFT");
    }

    @Test
    void 중간_구간은_코스_시작점_대신_근처_이름과_좌표로_쓰고_확인을_요청() {
        Map<String, Object> d = draft(mid());
        check(d, "경로 위 지점 (33.44000, 126.28000)", "07:00", "곽지과물해수욕장 근처 (33.45000, 126.30000)", "08:30");
        assertThat((List<?>) d.get("confirm")).hasSize(2);
    }

    @Test
    @SuppressWarnings("unchecked")
    void cut_route_결과를_넘기면_구간_끝이_코스_끝일_때_이름을_쓴다() {
        // 고내포구(코스 끝)에서 출발하는 역방향 5km
        var out = (Map<String, Object>) cut.execute(Map.of("courseIds", List.of("olle-15b"), "distanceKm", 5,
                "startLat", 33.467055, "startLng", 126.33747));
        var seg = (Map<String, Object>) ((Map<String, Object>) out.get("segments")).get("olle-15b");
        double[] s = (double[]) seg.get("start"), e = (double[]) seg.get("end");
        Map<String, Object> d = draft("startLat", s[0], "startLng", s[1], "endLat", e[0], "endLng", e[1]);
        assertThat(d).containsEntry("deliveryPlace", "고내포구. 제주올레공식안내소");
        assertThat((String) d.get("pickupPlace")).startsWith(seg.get("endName") + " (");
    }

    @Test
    void 왕복이면_전달_장소와_회수_장소가_같다() {
        Map<String, Object> d = draft(mid("roundTrip", true));
        assertThat(d.get("pickupPlace")).isEqualTo(d.get("deliveryPlace"));
        assertThat(draft(mid("roundTrip", true, "deliveryPlace", "협재 주차장")))
                .containsEntry("pickupPlace", "협재 주차장").doesNotContainKey("confirm");
    }

    @Test
    @SuppressWarnings("unchecked")
    void 숙소에서_걸어가면_두_곳을_선택지로_주고_이동_시간을_더한다() {
        // 1km 걷기 = 15분
        Map<String, Object> d = draft(mid("roundTrip", true, "approachKm", 1.0, "lodgingName", "한림 게스트하우스"));
        String spot = "경로 위 지점 (33.44000, 126.28000)";
        check(d, spot, "07:15", spot, "08:45");
        var options = (List<Map<String, Object>>) d.get("deliveryOptions");
        assertThat(options).extracting(o -> o.get("deliverTo")).containsExactly("SEGMENT_START", "LODGING");
        check(options.get(1), "한림 게스트하우스", "07:00", "한림 게스트하우스", "09:00");   // 돌아가는 15분 포함
    }

    @Test
    void 숙소를_고르면_그대로_쓰고_다시_묻지_않는다() {
        Map<String, Object> d = draft(mid("approachKm", 1.0, "lodgingName", "한림 게스트하우스", "deliverTo", "LODGING"));
        check(d, "한림 게스트하우스", "07:00", "곽지과물해수욕장 근처 (33.45000, 126.30000)", "08:45");
        assertThat(d).doesNotContainKey("deliveryOptions");
    }

    @Test
    void 걸어갈_수_없는_거리면_이동_시간을_지어내지_않고_알린다() {
        Map<String, Object> d = draft("approachKm", 12.0, "lodgingName", "애월 펜션");
        check(d, "한림항도선대합실", "07:00", "고내포구. 제주올레공식안내소", "08:30");
        assertThat(d).doesNotContainKey("deliveryOptions");
        assertThat(d.get("confirm").toString()).contains("이동 시간");
    }

    @Test
    void 스테이션에서_받으면_한림_스테이션() {
        Map<String, Object> d = draft("startLat", station.lat(), "startLng", station.lng(), "roundTrip", true, "deliverTo", "STATION");
        check(d, station.name(), "07:00", station.name(), "08:30");
        assertThat(d).doesNotContainKey("confirm");
    }

    @Test
    void 없는_코스면_오류() {   // #19
        assertThatThrownBy(() -> draft("courseId", "olle-99")).hasMessageContaining("olle-99");
    }

    @Test
    void 걷는_거리는_3km까지만_시간에_넣는다() {   // #19
        assertThat(draft(mid("approachKm", 3.0))).containsEntry("deliveryAt", "2026-12-18T07:45");   // 3km × 15분
        assertThat(draft(mid("approachKm", 3.1))).containsEntry("deliveryAt", "2026-12-18T07:00");
    }

    @Test
    void 제주_밖_좌표면_이름을_지어내지_않고_위치_확인을_요청() {   // #19
        Map<String, Object> d = draft("startLat", 37.5665, "startLng", 126.978, "endLat", 37.57, "endLng", 126.98);
        assertThat((String) d.get("deliveryPlace")).startsWith("경로 위 지점");
        assertThat(d.get("confirm").toString()).contains("전달 장소", "회수 장소");
    }

    @Test
    void 자정을_넘기면_회수_날짜가_다음_날() {   // #19
        assertThat(draft("startTime", "2026-12-18T23:00")).containsEntry("pickupAt", "2026-12-19T00:30");
    }
}
