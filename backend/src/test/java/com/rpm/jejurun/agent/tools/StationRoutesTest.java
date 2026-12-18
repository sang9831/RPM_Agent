package com.rpm.jejurun.agent.tools;

import com.rpm.jejurun.config.properties.AppProperties;
import com.rpm.jejurun.course.repository.CourseRepository;
import com.rpm.jejurun.course.util.GeoUtils;
import com.rpm.jejurun.rpm.RpmDataRepository;
import com.rpm.jejurun.rpm.RpmDataRepository.StartRoute;
import com.rpm.jejurun.rpm.RpmDataRepository.Station;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/**
 * 실제 코스 데이터(data/courses.json 38개)로 스테이션 출발 구간을 검사합니다 (#9).
 * rpm.sample.json의 startRoutes가 cut_route로 자른 결과와 맞는지, near 기준이 후보 코스만 고르는지 봅니다.
 */
class StationRoutesTest {

    private CourseRepository courses;
    private RpmDataRepository rpm;
    private Station station;

    @BeforeEach
    void setUp() throws Exception {
        AppProperties props = new AppProperties("http://localhost:3000", "../data",
                new AppProperties.Agent("test-model", 1000, 15), 6.0,
                new AppProperties.PublicData(""), new AppProperties.Kakao(""));
        courses = new CourseRepository(props);
        courses.load();
        rpm = new RpmDataRepository(props);
        rpm.load();
        station = rpm.stations().getFirst();
    }

    @Test
    void 실제_코스_데이터를_읽는다() {
        assertThat(courses.findAll()).hasSize(38);
    }

    @Test
    void near는_한림_후보_코스만_true() {
        FindStationTool tool = new FindStationTool(rpm, courses);
        for (String id : List.of("olle-14", "olle-15a", "olle-15b")) {
            assertThat(tool.execute(Map.of("courseIds", List.of(id))).toString()).as(id).contains("near=true");
        }
        for (String id : List.of("olle-13", "olle-16", "dulle-1")) {
            assertThat(tool.execute(Map.of("courseIds", List.of(id))).toString()).as(id).contains("near=false");
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void startRoutes는_cut_route_결과와_맞는다() {
        CutRouteTool cut = new CutRouteTool(courses, new AppProperties(null, "../data", null, 6.0, null, null));
        assertThat(station.startRoutes()).isNotEmpty();
        for (StartRoute r : station.startRoutes()) {
            Map<String, Object> out = (Map<String, Object>) cut.execute(Map.of(
                    "courseIds", List.of(r.courseId()), "distanceKm", r.distanceKm(),
                    "startLat", station.lat(), "startLng", station.lng(), "roundTrip", true));
            Map<String, Object> seg = (Map<String, Object>) ((Map<String, Object>) out.get("segments")).get(r.courseId());
            String label = r.courseId() + " " + r.distanceKm() + "km";

            assertThat((double) seg.get("distanceKm")).as(label).isCloseTo(r.distanceKm(), within(0.2));
            List<double[]> route = (List<double[]>) seg.get("route");
            double[] turn = route.get(route.size() / 2);
            assertThat(GeoUtils.haversineKm(turn[0], turn[1], r.turnLat(), r.turnLng())).as(label + " 반환점").isLessThan(0.05);
            assertThat(r.turnKm() - r.entryKm()).as(label + " 편도").isCloseTo(r.distanceKm() / 2, within(0.1));
            double[] start = (double[]) seg.get("start");
            assertThat(GeoUtils.haversineKm(start[0], start[1], station.lat(), station.lng())).as(label + " 진입점").isLessThan(0.05);
        }
    }

    @Test
    void 예시_위치임을_밝힌다() {
        assertThat(station.locationNote()).contains("예시");
    }
}
