package com.rpm.jejurun.agent.tools;

import com.rpm.jejurun.agent.AgentTool;
import com.rpm.jejurun.course.Course;
import com.rpm.jejurun.course.CourseRepository;
import org.springframework.stereotype.Component;

import java.util.*;

/** 추천 점수 규칙 (기획서 예시, 기준값은 테스트하며 조정) */
@Component
public class ScoreCoursesTool implements AgentTool {

    private static final double STRONG_WIND = 9.0;
    private static final double RAIN_PROB = 60.0;
    private static final double HOT = 28.0;

    private final CourseRepository courses;

    public ScoreCoursesTool(CourseRepository courses) {
        this.courses = courses;
    }

    @Override public String name() { return "score_courses"; }

    @Override public String description() {
        return "후보 코스에 날씨·시간대·계절 점수를 매겨 순위를 정하고 상위 3개를 돌려준다. get_weather와 search_courses 결과를 받은 뒤 부른다.";
    }

    @Override public Map<String, Object> properties() {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("courseIds", Map.of("type", "array", "items", Map.of("type", "string"), "description", "후보 코스 ID"));
        p.put("windMs", AgentTool.prop("number", "풍속 m/s"));
        p.put("rainProb", AgentTool.prop("number", "강수확률 %"));
        p.put("tempC", AgentTool.prop("number", "기온 ℃"));
        p.put("timeOfDay", AgentTool.enumProp("시간대", "SUNRISE", "DAY", "SUNSET"));
        p.put("season", AgentTool.enumProp("계절", "SPRING", "SUMMER", "AUTUMN", "WINTER"));
        return p;
    }

    @Override public List<String> required() { return List.of("courseIds"); }

    @Override public Object execute(Map<String, Object> input) {
        double wind = AgentTool.num(input, "windMs", 0.0);
        double rain = AgentTool.num(input, "rainProb", 0.0);
        double temp = AgentTool.num(input, "tempC", 15.0);
        String time = AgentTool.str(input, "timeOfDay", "DAY");
        String season = AgentTool.str(input, "season", null);

        List<Map<String, Object>> scored = new ArrayList<>();
        for (String id : AgentTool.strList(input, "courseIds")) {
            Optional<Course> oc = courses.findById(id);
            if (oc.isEmpty()) continue;
            Course c = oc.get();
            boolean sea = "SEA".equals(c.type());
            boolean forest = "FOREST".equals(c.type());
            int score = 0;
            List<String> why = new ArrayList<>();

            if (wind >= STRONG_WIND) {
                if (forest) { score += 2; why.add("강풍-숲길 가점"); }
                if (sea) { score -= 2; why.add("강풍-바다길 감점"); }
            } else if (rain < RAIN_PROB && sea) {
                score += 1; why.add("맑고 바람 약함-바다길 가점");
            }
            if (rain >= RAIN_PROB) {
                if ("PAVED".equals(c.tags().surface())) { score += 1; why.add("비-포장 가점"); }
                if (!"PAVED".equals(c.tags().surface())) { score -= 2; why.add("비-바윗길/흙길 감점"); }
            }
            if (temp >= HOT) {
                if (forest) { score += 1; why.add("더위-숲길 가점"); }
                if (sea && c.lengthKm() > 10) { score -= 1; why.add("더위-그늘 없는 해안 장거리 감점"); }
            }
            if ("SUNRISE".equals(time) && "EAST".equals(c.tags().coast())) { score += 2; why.add("일출-동쪽 해안"); }
            if ("SUNSET".equals(time)) {
                if ("WEST".equals(c.tags().coast())) { score += 2; why.add("일몰-서쪽 해안"); }
                if (forest) continue; // 일몰 시간대 숲길 제외 (안전 규칙)
            }
            if (season != null && c.tags().seasons() != null && c.tags().seasons().contains(season)) {
                score += 1; why.add("계절 풍경");
            }
            scored.add(Map.of("id", id, "score", score, "factors", why));
        }
        scored.sort(Comparator.comparingInt(m -> -((Integer) m.get("score"))));
        return Map.of("ranked", scored.subList(0, Math.min(3, scored.size())));
    }
}
