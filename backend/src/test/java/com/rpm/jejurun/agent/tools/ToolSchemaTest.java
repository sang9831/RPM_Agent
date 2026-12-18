package com.rpm.jejurun.agent.tools;

import com.rpm.jejurun.agent.tools.*;
import com.rpm.jejurun.config.properties.AppProperties;
import com.rpm.jejurun.config.properties.EstimateProperties;
import com.rpm.jejurun.config.properties.ScoreProperties;
import com.rpm.jejurun.course.repository.CourseRepository;
import com.rpm.jejurun.place.PlaceSearchService;
import com.rpm.jejurun.rpm.RpmDataRepository;
import com.rpm.jejurun.weather.service.SunTimesService;
import com.rpm.jejurun.weather.service.WeatherService;
import com.rpm.jejurun.weather.service.WeatherWarningService;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** AI에 알려 주는 입력 스키마와 도구가 실제로 읽는 이름이 같은지 확인 (#19). 키가 없어 네트워크는 쓰지 않음 */
class ToolSchemaTest {

    static ToolRegistry registry;

    @BeforeAll
    static void setUp() throws Exception {
        AppProperties props = new AppProperties(null, "../data", null, 7.0,
                new AppProperties.PublicData(""), new AppProperties.Kakao(""));
        CourseRepository courses = new CourseRepository(props);
        courses.load();
        RpmDataRepository rpm = new RpmDataRepository(props);
        rpm.load();
        SunTimesService sun = new SunTimesService(props);
        EstimateProperties est = EstimateProperties.defaults();
        registry = new ToolRegistry(List.of(
                new GeocodePlaceTool(new PlaceSearchService(props)),
                new GetWeatherTool(new WeatherService(props), new WeatherWarningService(props)),
                new GetSunTimesTool(sun),
                new SearchCoursesTool(courses),
                new ScoreCoursesTool(courses),
                new CutRouteTool(courses, props, est, sun),
                new FindStationTool(rpm, courses),
                new SuggestGearTool(courses, rpm, ScoreProperties.defaults()),
                new DraftGearDropTool(courses, rpm, est)));
    }

    /** 도구마다 모든 파라미터를 채운 입력 */
    static final Map<String, Map<String, Object>> FULL_INPUT = Map.of(
            "geocode_place", Map.of("query", "애월"),
            "get_weather", Map.of("lat", 33.5, "lng", 126.5, "datetime", "2026-12-18T07:00"),
            "get_sun_times", Map.of("date", "2026-12-18", "lat", 33.5, "lng", 126.5),
            "search_courses", Map.of("types", List.of("SEA"), "region", "JEJU_WEST", "maxClimb", "LOW",
                    "includeIsland", false, "lat", 33.46, "lng", 126.33, "radiusKm", 3),
            "score_courses", Map.of("courseIds", List.of("olle-15b"), "windMs", 3, "rainProb", 10, "tempC", 12, "sky", "맑음",
                    "timeOfDay", "DAY", "season", "WINTER", "preferCoast", true, "distanceKm", 5, "roundTrip", false),
            "cut_route", Map.of("courseIds", List.of("olle-15b"), "distanceKm", 5, "startLat", 33.42, "startLng", 126.26,
                    "roundTrip", true, "preferCoast", true, "walk", false, "paceMinPerKm", 6, "date", "2026-12-18", "startTime", "10:00"),
            "find_station", Map.of("courseIds", List.of("olle-15b"), "lat", 33.42, "lng", 126.26),
            "suggest_gear", Map.of("courseId", "olle-15b", "distanceKm", 5, "windMs", 3, "rainProb", 10, "visitStation", true),
            "draft_gear_drop", draftInput());

    private static Map<String, Object> draftInput() {
        Map<String, Object> in = new HashMap<>(Map.of("courseId", "olle-15b", "startTime", "2026-12-18T07:00", "runMinutes", 40,
                "startLat", 33.44, "startLng", 126.28, "endLat", 33.45, "endLng", 126.30));
        in.putAll(Map.of("roundTrip", false, "approachKm", 1, "lodgingName", "숙소", "deliverTo", "LODGING",
                "deliveryPlace", "로비", "pickupPlace", "주차장"));
        return in;
    }

    @Test
    void 도구_9개가_이름으로_등록된다() {
        assertThat(registry.all()).extracting(AgentTool::name).containsExactlyInAnyOrderElementsOf(FULL_INPUT.keySet()).hasSize(9);
        assertThatThrownBy(() -> registry.execute("no_such_tool", Map.of()))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("no_such_tool");
    }

    @Test
    void 스키마의_파라미터와_도구가_읽는_이름이_같다() {
        for (AgentTool tool : registry.all()) {
            Set<String> read = new TreeSet<>();
            Map<String, Object> input = new HashMap<>(FULL_INPUT.get(tool.name())) {
                @Override public Object get(Object key) {
                    read.add((String) key);
                    return super.get(key);
                }
            };
            tool.execute(input);
            assertThat(read).as(tool.name()).isEqualTo(new TreeSet<>(tool.properties().keySet()));
        }
    }

    @Test
    void 필수_파라미터는_스키마에_있고_모든_파라미터에_형식과_설명이_있다() {
        for (AgentTool tool : registry.all()) {
            assertThat(tool.description()).as(tool.name()).isNotBlank();
            assertThat(tool.properties().keySet()).as(tool.name()).containsAll(tool.required());
            tool.properties().forEach((name, schema) -> {
                String label = tool.name() + "." + name;
                Map<?, ?> s = (Map<?, ?>) schema;
                assertThat(s.get("type")).as(label).isIn("string", "number", "boolean", "array");
                assertThat((String) s.get("description")).as(label).isNotBlank();
                if ("array".equals(s.get("type"))) assertThat(s.get("items")).as(label).isNotNull();
            });
        }
    }

    @Test
    void 필수_파라미터만_있어도_실행된다() {
        for (AgentTool tool : registry.all()) {
            if (tool.name().equals("find_station")) continue;   // courseIds나 좌표 중 하나가 필요 (FindStationToolTest)
            Map<String, Object> input = new HashMap<>(FULL_INPUT.get(tool.name()));
            input.keySet().retainAll(tool.required());
            assertThat(tool.execute(input)).as(tool.name()).isNotNull();
        }
    }
}
