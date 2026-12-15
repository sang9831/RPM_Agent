package com.rpm.jejurun.agent.tools;

import com.rpm.jejurun.agent.AgentTool;
import com.rpm.jejurun.course.Course;
import com.rpm.jejurun.course.CourseRepository;
import org.springframework.stereotype.Component;

import java.util.*;

/** AI 장비 기본값 규칙 (예시). 실제 품목은 RPM 장비 구성 확정 후 그 목록 안에서만 고릅니다. */
@Component
public class SuggestGearTool implements AgentTool {

    private final CourseRepository courses;

    public SuggestGearTool(CourseRepository courses) {
        this.courses = courses;
    }

    @Override public String name() { return "suggest_gear"; }

    @Override public String description() {
        return "코스와 날씨로 빌릴 장비 기본값과 이유를 정한다. 사용자가 장비를 빌리겠다고 했을 때만 부른다.";
    }

    @Override public Map<String, Object> properties() {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("courseId", AgentTool.prop("string", "코스 ID"));
        p.put("distanceKm", AgentTool.prop("number", "달릴 거리 km"));
        p.put("windMs", AgentTool.prop("number", "풍속 m/s"));
        p.put("rainProb", AgentTool.prop("number", "강수확률 %"));
        p.put("visitStation", AgentTool.prop("boolean", "스테이션 방문 여부"));
        return p;
    }

    @Override public List<String> required() { return List.of("courseId", "distanceKm"); }

    @Override public Object execute(Map<String, Object> input) {
        Course c = courses.findById(AgentTool.str(input, "courseId", "")).orElseThrow();
        double dist = AgentTool.num(input, "distanceKm", c.lengthKm());
        double wind = AgentTool.num(input, "windMs", 0.0);
        double rain = AgentTool.num(input, "rainProb", 0.0);
        boolean station = AgentTool.bool(input, "visitStation", false);

        List<Map<String, String>> items = new ArrayList<>();
        if ("FOREST".equals(c.type()) || "TRAIL".equals(c.tags().surface())) {
            items.add(item("shoes-trail", "숲길 · 흙길·돌길 → 트레일 러닝화"));
        } else {
            items.add(item("shoes-road", "포장 구간 위주 → 로드 러닝화"));
        }
        if (rain >= 60) {
            items.add(item("rain-jacket", "강수확률 " + (int) rain + "% → 방수 겉옷"));
        } else if ("SEA".equals(c.type()) && wind >= 9) {
            items.add(item("windbreaker", "바람 " + wind + "m/s · 해안 구간 → 겉옷"));
        }
        if (dist >= 10) items.add(item("recovery", dist + "km → 달린 뒤 리커버리 디바이스"));
        if (station) items.add(item("storage", "스테이션 방문 → 짐 보관"));
        return Map.of("items", items, "sampleData", true);
    }

    private Map<String, String> item(String gearId, String reason) {
        return Map.of("gearId", gearId, "reason", reason);
    }
}
