package com.rpm.jejurun.agent.tools;

import com.rpm.jejurun.config.properties.AppProperties;
import com.rpm.jejurun.course.repository.CourseRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 실제 코스 데이터(data/courses.json 38개)로 검색합니다 (#15).
 * 기준 좌표는 카카오 주소 검색 결과(애월읍, 성산읍)와 장소 검색 결과(제주신라호텔)입니다.
 * 기대 거리는 파이썬으로 따로 잰 값입니다.
 */
class SearchCoursesToolTest {

    private static final double[] AEWOL = {33.46219, 126.32897};
    private static final double[] SEONGSAN = {33.44223, 126.91101};
    private static final double[] JEJU_CITY_HALL = {33.4996, 126.5312};
    private static final double[] CHUJA = {33.9529, 126.3148};

    private SearchCoursesTool tool;

    @BeforeEach
    void setUp() throws Exception {
        AppProperties props = new AppProperties("http://localhost:3000", "../data",
                new AppProperties.Agent("test-model", 1000, 15), 6.0,
                new AppProperties.PublicData(""), new AppProperties.Kakao(""));
        CourseRepository courses = new CourseRepository(props);
        courses.load();
        tool = new SearchCoursesTool(courses);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> search(double[] at, String... types) {
        Map<String, Object> in = new HashMap<>();
        in.put("types", List.of(types));
        if (at != null) {
            in.put("lat", at[0]);
            in.put("lng", at[1]);
        }
        return (Map<String, Object>) tool.execute(in);
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> list(Map<String, Object> r, String key) {
        return (List<Map<String, Object>>) r.get(key);
    }

    private static List<Object> ids(List<Map<String, Object>> items) {
        return items.stream().map(m -> m.get("id")).toList();
    }

    @Test
    void 애월_근처_바다는_3km_안_코스를_가까운_순으로() {
        Map<String, Object> r = search(AEWOL, "SEA");
        assertThat(ids(list(r, "courses"))).containsExactly("olle-15b", "olle-16");   // 0.4km, 1.0km
        assertThat(list(r, "courses")).allSatisfy(c -> assertThat(c).containsEntry("distanceBand", "NEAR"));
        assertThat(r).doesNotContainKey("widenedToKm");
    }

    @Test
    void 성산_숲길은_15km까지_넓혀_거리를_알린다() {
        Map<String, Object> r = search(SEONGSAN, "FOREST");
        assertThat(r).containsEntry("widenedToKm", 15.0);
        assertThat(list(r, "courses")).singleElement().satisfies(c -> {
            assertThat(c).containsEntry("id", "olle-3a").containsEntry("distanceBand", "FAR");
            assertThat((double) c.get("distanceKm")).isBetween(4.0, 4.5);
        });
    }

    @Test
    void 제주시청_숲길은_3km_밖이라_FAR_후보들() {
        Map<String, Object> r = search(JEJU_CITY_HALL, "FOREST");
        assertThat(ids(list(r, "courses"))).startsWith("dulle-9", "dulle-8", "dulle-7");   // 9.8, 11.3, 12.3km
    }

    @Test
    void 섬을_원하지_않으면_15km_안에_없을_때_가장_가까운_코스와_조건_힌트() {
        Map<String, Object> r = search(CHUJA, "SEA");
        assertThat(r).containsEntry("count", 0);
        assertThat(list(r, "courses")).isEmpty();
        assertThat(list(r, "nearest")).hasSize(2)
                .allSatisfy(c -> assertThat((double) c.get("distanceKm")).isGreaterThan(15));
        // 섬 코스를 포함하면 추자도 코스가 나온다는 힌트
        assertThat(list(r, "relax")).anySatisfy(x -> assertThat(x).containsEntry("change", "includeIsland"));
    }

    @Test
    void 좌표가_없으면_조건만으로_찾고_섬은_빼며_주의_문구를_넘긴다() {
        Map<String, Object> r = search(null);
        assertThat((int) r.get("count")).isEqualTo(34);   // 38개 중 섬 코스 4개 제외
        assertThat(list(r, "courses")).noneSatisfy(c -> assertThat(c).containsEntry("type", "ISLAND"));
        assertThat(list(r, "courses")).filteredOn(c -> "olle-7".equals(c.get("id"))).singleElement()
                .satisfies(c -> assertThat(c).doesNotContainKey("routeIncomplete").containsKey("notice"));  // 우회 구간은 길찾기 경로로 채움 (#8)
        assertThat(list(r, "courses")).filteredOn(c -> "dulle-3".equals(c.get("id"))).singleElement()
                .satisfies(c -> assertThat(c).containsKey("notice"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void 조건에_맞는_코스가_없으면_어느_조건을_빼면_되는지() {
        Map<String, Object> r = (Map<String, Object>) tool.execute(Map.of("types", List.of("FOREST"), "region", "CHUJA"));
        assertThat(r).containsEntry("count", 0);
        assertThat(list(r, "relax")).extracting(x -> x.get("change")).contains("types", "region");
    }

    @Test
    void 제주_밖_좌표면_후보는_비고_가장_가까운_2개와_거리() {   // #19
        Map<String, Object> r = search(new double[]{37.5665, 126.978});   // 서울시청
        assertThat(r).containsEntry("count", 0).doesNotContainKey("widenedToKm");
        assertThat(list(r, "nearest")).hasSize(2).allSatisfy(c ->
                assertThat((double) c.get("distanceKm")).isGreaterThan(400));
        assertThat(list(r, "nearest")).allSatisfy(c -> assertThat(c).doesNotContainKey("distanceBand"));
    }

    @Test
    void 반경은_15km를_넘지_않고_0이면_넓혀_찾는다() {   // #19
        Map<String, Object> wide = run(Map.of("lat", AEWOL[0], "lng", AEWOL[1], "radiusKm", 1000));
        assertThat(list(wide, "courses")).isNotEmpty().allSatisfy(c -> assertThat((double) c.get("distanceKm")).isLessThanOrEqualTo(15.0));
        Map<String, Object> zero = run(Map.of("lat", AEWOL[0], "lng", AEWOL[1], "radiusKm", 0));
        assertThat(zero).containsEntry("widenedToKm", 15.0).containsEntry("count", wide.get("count"));
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> run(Map<String, Object> in) {
        return (Map<String, Object>) tool.execute(in);
    }
}
