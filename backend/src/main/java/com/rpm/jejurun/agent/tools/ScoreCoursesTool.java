package com.rpm.jejurun.agent.tools;

import com.rpm.jejurun.agent.tools.AgentTool;
import com.rpm.jejurun.config.properties.EstimateProperties;
import com.rpm.jejurun.config.properties.ScoreProperties;
import com.rpm.jejurun.course.domain.Course;
import com.rpm.jejurun.course.repository.CourseRepository;
import com.rpm.jejurun.course.util.RouteProfile;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * 추천 점수 규칙 (#16, 기획서 "추천 점수 규칙"). 기준값과 점수 크기는 app.score 설정.
 *
 * <ul>
 *   <li>바람 강함: 숲길 +2, 바다길 −2</li>
 *   <li>맑고 바람 약함 (하늘 맑음·구름많음, 비 아님): 바다길 +1</li>
 *   <li>비 예보: 포장 +1, 바윗길·흙길 −2, 짧은 코스(10km 이하) +1</li>
 *   <li>더움: 숲길 +1, 그늘 없는 해안 장거리 −1, 이른 아침(일출 시간대)이면 해안도 +1</li>
 *   <li>일출: 동쪽 해안 +2 / 일몰: 서쪽 해안 +2, 숲길 제외 (안전)</li>
 *   <li>계절 풍경 +1</li>
 *   <li>바다 선호(preferCoast): 원하는 거리 구간 중 바다 가까운 비율이 가장 높은 곳 기준
 *       80% 이상 +3, 50% 이상 +2, 20% 미만 −2. 코스 전체 type(SEA)이 아니라 실제 해안 구간으로 판단 (#17)</li>
 * </ul>
 * 점수가 같으면 들어온 순서(검색 결과 순서: 가까운 순)를 유지합니다.
 */
@Component
public class ScoreCoursesTool implements AgentTool {

    private final CourseRepository courses;
    private final ScoreProperties sp;
    private final EstimateProperties est;

    @Autowired
    public ScoreCoursesTool(CourseRepository courses, ScoreProperties sp, EstimateProperties est) {
        this.courses = courses;
        this.sp = sp != null ? sp : ScoreProperties.defaults();
        this.est = est != null ? est : EstimateProperties.defaults();
    }

    public ScoreCoursesTool(CourseRepository courses) {
        this(courses, null, null);
    }

    @Override public String name() { return "score_courses"; }

    @Override public String description() {
        return "후보 코스에 날씨·시간대·계절·바다 선호 점수를 매겨 순위를 정하고 상위 3개와 점수 근거를 돌려준다. get_weather와 search_courses 결과를 받은 뒤 부른다.";
    }

    @Override public Map<String, Object> properties() {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("courseIds", Map.of("type", "array", "items", Map.of("type", "string"), "description", "후보 코스 ID"));
        p.put("windMs", AgentTool.prop("number", "풍속 m/s (get_weather)"));
        p.put("rainProb", AgentTool.prop("number", "강수확률 % (get_weather)"));
        p.put("tempC", AgentTool.prop("number", "기온 ℃ (get_weather)"));
        p.put("sky", AgentTool.prop("string", "하늘 상태 (get_weather의 sky: 맑음, 구름많음, 흐림, 비 등)"));
        p.put("timeOfDay", AgentTool.enumProp("시간대", "SUNRISE", "DAY", "SUNSET"));
        p.put("season", AgentTool.enumProp("계절", "SPRING", "SUMMER", "AUTUMN", "WINTER"));
        p.put("preferCoast", AgentTool.prop("boolean", "사용자가 바다를 보며 달리고 싶어 하면 true"));
        p.put("distanceKm", AgentTool.prop("number", "원하는 거리 km (바다 구간 판단용)"));
        p.put("roundTrip", AgentTool.prop("boolean", "왕복이면 true (바다 구간은 편도 거리로 판단)"));
        return p;
    }

    @Override public List<String> required() { return List.of("courseIds"); }

    @Override public Object execute(Map<String, Object> input) {
        double wind = AgentTool.num(input, "windMs", 0.0);
        double rain = AgentTool.num(input, "rainProb", 0.0);
        double temp = AgentTool.num(input, "tempC", 15.0);
        String sky = AgentTool.str(input, "sky", null);
        String time = AgentTool.str(input, "timeOfDay", "DAY");
        String season = AgentTool.str(input, "season", null);
        boolean preferCoast = AgentTool.bool(input, "preferCoast", false);
        double distance = AgentTool.num(input, "distanceKm", 0.0);
        boolean roundTrip = AgentTool.bool(input, "roundTrip", false);

        boolean windy = wind >= sp.strongWindMs();
        boolean rainy = rain >= sp.rainProb() || isRainSky(sky);
        boolean hot = temp >= sp.hotC();
        // 하늘 상태를 모르면(예전 호출) 비·강풍이 아닌 것만으로 맑다고 봄
        boolean clear = !windy && !rainy && (sky == null || sky.contains("맑") || sky.contains("구름많"));

        List<Map<String, Object>> scored = new ArrayList<>();
        List<Map<String, Object>> excluded = new ArrayList<>();
        for (String id : AgentTool.strList(input, "courseIds")) {
            Optional<Course> oc = courses.findById(id);
            if (oc.isEmpty()) continue;
            Course c = oc.get();
            boolean sea = "SEA".equals(c.type()) || "ISLAND".equals(c.type());
            boolean forest = "FOREST".equals(c.type());
            String surface = c.tags() != null ? c.tags().surface() : null;
            String coast = c.tags() != null ? c.tags().coast() : null;
            List<Map<String, Object>> factors = new ArrayList<>();

            if ("SUNSET".equals(time) && forest) {   // 안전 규칙: 일몰 시간대 숲길은 순위에서 뺌
                excluded.add(Map.of("id", id, "reason", "일몰 시간대 숲길 제외"));
                continue;
            }
            if (windy) {
                if (forest) add(factors, "강풍-숲길", sp.windPoints());
                if (sea) add(factors, "강풍-바다길", -sp.windPoints());
            } else if (clear && sea) {
                add(factors, "맑고 바람 약함-바다길", sp.clearSeaPoints());
            }
            if (rainy) {
                if ("PAVED".equals(surface)) add(factors, "비-포장", sp.rainPavedPoints());
                else add(factors, "비-바윗길·흙길", -sp.rainRoughPoints());
                if (c.lengthKm() <= sp.shortCourseKm()) add(factors, "비-짧은 코스", sp.rainShortPoints());
            }
            if (hot) {
                if (forest) add(factors, "더위-숲길", sp.hotPoints());
                if (sea && "SUNRISE".equals(time)) add(factors, "더위-이른 아침 해안", sp.hotPoints());
                else if (sea && c.lengthKm() > sp.longCoastKm()) add(factors, "더위-그늘 없는 해안 장거리", -sp.hotPoints());
            }
            if ("SUNRISE".equals(time) && "EAST".equals(coast)) add(factors, "일출-동쪽 해안", sp.sunPoints());
            if ("SUNSET".equals(time) && "WEST".equals(coast)) add(factors, "일몰-서쪽 해안", sp.sunPoints());
            if (season != null && c.tags() != null && c.tags().seasons() != null && c.tags().seasons().contains(season)) {
                add(factors, "계절 풍경", sp.seasonPoints());
            }

            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", id);
            if (preferCoast) {
                double len = distance > 0 ? (roundTrip ? distance / 2 : distance) : c.lengthKm();
                Double ratio = RouteProfile.bestCoastRatio(c, len, est.coastNearM());
                if (ratio != null) {
                    row.put("coastRatio", Math.round(ratio * 100) / 100.0);
                    if (ratio >= 0.8) add(factors, "바다 선호-해안 구간 충분", 3);
                    else if (ratio >= 0.5) add(factors, "바다 선호-해안 구간 절반 이상", 2);
                    else if (ratio < 0.2) add(factors, "바다 선호-바다가 거의 안 보임", -2);
                }
            }
            row.put("score", factors.stream().mapToInt(f -> (Integer) f.get("points")).sum());
            row.put("factors", factors);
            scored.add(row);
        }
        // 안정 정렬: 점수가 같으면 검색 결과 순서(가까운 순) 유지
        scored.sort(Comparator.comparingInt(m -> -((Integer) m.get("score"))));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ranked", scored.subList(0, Math.min(3, scored.size())));
        if (!excluded.isEmpty()) out.put("excluded", excluded);
        return out;
    }

    private static boolean isRainSky(String sky) {
        return sky != null && (sky.contains("비") || sky.contains("눈") || sky.contains("소나기"));
    }

    private static void add(List<Map<String, Object>> factors, String rule, int points) {
        factors.add(Map.of("rule", rule, "points", points));
    }
}
