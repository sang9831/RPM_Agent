package com.rpm.jejurun.agent.tools;

import com.rpm.jejurun.config.properties.AppProperties;
import com.rpm.jejurun.course.repository.CourseRepository;
import com.rpm.jejurun.rpm.RpmDataRepository;
import com.rpm.jejurun.rpm.RpmDataRepository.Station;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** 입력 종류별 결과와 경계값 (#19). 코스별 near 판정과 startRoutes 거리는 StationRoutesTest에 있음 */
class FindStationToolTest {

    static FindStationTool tool;
    static Station station;

    @BeforeAll
    static void setUp() throws Exception {
        AppProperties props = new AppProperties(null, "../data", null, 7.0, null, null);
        CourseRepository courses = new CourseRepository(props);
        courses.load();
        RpmDataRepository rpm = new RpmDataRepository(props);
        rpm.load();
        station = rpm.stations().getFirst();
        tool = new FindStationTool(rpm, courses);
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> find(Map<String, Object> in) {
        return (Map<String, Object>) tool.execute(in);
    }

    @Test
    void 코스와_좌표가_모두_없거나_좌표가_반쪽이면_오류_안내() {
        assertThat(find(Map.of())).containsOnlyKeys("error");
        assertThat(find(Map.of("lat", 33.4))).containsOnlyKeys("error");
    }

    @Test
    void 없는_코스만_주면_오류_안내_섞여_있으면_있는_코스만() {
        assertThat(find(Map.of("courseIds", List.of("olle-99")))).containsOnlyKeys("error");
        assertThat(find(Map.of("courseIds", List.of("olle-99", "olle-15b"))).get("courseDistanceKm"))
                .asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.MAP).containsOnlyKeys("olle-15b");
    }

    @Test
    void 좌표만_주면_1km_안팎으로_near를_정한다() {
        double kmPerLat = 111.195;
        assertThat(find(Map.of("lat", station.lat(), "lng", station.lng())))
                .containsEntry("distanceKm", 0.0).containsEntry("near", true).containsEntry("startRoutes", station.startRoutes());
        assertThat(find(Map.of("lat", station.lat() + 0.99 / kmPerLat, "lng", station.lng()))).containsEntry("near", true);
        assertThat(find(Map.of("lat", station.lat() + 1.01 / kmPerLat, "lng", station.lng()))).containsEntry("near", false);
    }

    @Test
    void 제주_밖_좌표면_near가_아니고_거리를_그대로_알린다() {
        Map<String, Object> seoul = find(Map.of("lat", 37.5665, "lng", 126.978));
        assertThat(seoul).containsEntry("near", false);
        assertThat((double) seoul.get("distanceKm")).isBetween(440.0, 480.0);
    }
}
