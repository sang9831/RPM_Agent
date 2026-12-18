package com.rpm.jejurun.agent.tools;

import com.rpm.jejurun.agent.tools.AgentTool;
import com.rpm.jejurun.config.properties.ScoreProperties;
import com.rpm.jejurun.course.domain.Course;
import com.rpm.jejurun.course.repository.CourseRepository;
import com.rpm.jejurun.rpm.RpmDataRepository;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.stream.Collectors;

/**
 * AI 장비 기본값 규칙 (#18, 기획서 "AI 장비 기본값 규칙"). 이유 문구는 AI가 아니라 규칙이 도구 결과 값으로 만듭니다.
 * RPM 장비 목록(gearCatalog)에 있는 품목만 돌려줍니다. 지금 목록은 예시 데이터입니다.
 */
@Component
public class SuggestGearTool implements AgentTool {

    static final double RECOVERY_KM = 10;

    private final CourseRepository courses;
    private final RpmDataRepository rpm;
    private final ScoreProperties score;   // 강풍·비 기준은 추천 점수와 같은 값을 씀

    public SuggestGearTool(CourseRepository courses, RpmDataRepository rpm, ScoreProperties score) {
        this.courses = courses;
        this.rpm = rpm;
        this.score = score;
    }

    @Override public String name() { return "suggest_gear"; }

    @Override public String description() {
        return "코스와 날씨로 빌릴 장비 기본값과 이유를 정한다. 사용자가 장비를 빌리겠다고 했을 때만 부른다.";
    }

    @Override public Map<String, Object> properties() {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("courseId", AgentTool.prop("string", "코스 ID"));
        p.put("distanceKm", AgentTool.prop("number", "달릴 거리 km (cut_route 구간의 distanceKm)"));
        p.put("windMs", AgentTool.prop("number", "풍속 m/s (get_weather 값 그대로, 예보가 없으면 생략)"));
        p.put("rainProb", AgentTool.prop("number", "강수확률 % (get_weather 값 그대로, 예보가 없으면 생략)"));
        p.put("visitStation", AgentTool.prop("boolean", "스테이션 방문 여부"));
        return p;
    }

    @Override public List<String> required() { return List.of("courseId", "distanceKm"); }

    @Override public Object execute(Map<String, Object> input) {
        String courseId = AgentTool.str(input, "courseId", "");
        Course c = courses.findById(courseId).orElseThrow(() -> new IllegalArgumentException("알 수 없는 코스예요: " + courseId));
        double dist = AgentTool.num(input, "distanceKm", c.lengthKm());
        Double wind = AgentTool.num(input, "windMs", null);
        Double rain = AgentTool.num(input, "rainProb", null);
        boolean sea = "SEA".equals(c.type()) || "ISLAND".equals(c.type());

        List<Map<String, String>> items = new ArrayList<>();
        switch (c.tags().surface()) {
            case "TRAIL" -> items.add(item("shoes-trail", "흙길이 있는 코스 → 흙길·돌길용 신발 추천"));
            case "ROCKY" -> items.add(item("shoes-trail", "바윗길이 있는 코스 → 흙길·돌길용 신발 추천"));
            default -> items.add(item("shoes-road", "포장길 위주 코스 → 로드 러닝화 추천"));
        }
        if (rain != null && rain >= score.rainProb()) {
            items.add(item("rain-jacket", "강수확률 " + number(rain) + "% → 방수 겉옷 추천"));   // 바람도 막으므로 바람막이와 겹쳐 넣지 않음
        } else if (sea && wind != null && wind >= score.strongWindMs()) {
            items.add(item("windbreaker", "바람 " + number(wind) + "m/s · 해안 코스 → 겉옷 추천"));
        }
        if (dist >= RECOVERY_KM) items.add(item("recovery", number(dist) + "km 달리기 → 리커버리 디바이스 추천"));
        if (AgentTool.bool(input, "visitStation", false)) items.add(item("storage", "스테이션 방문 → 짐 보관 추천"));

        Set<String> catalog = rpm.gearCatalog().stream().map(RpmDataRepository.GearItem::id).collect(Collectors.toSet());
        items.removeIf(i -> !catalog.contains(i.get("gearId")));

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("courseId", c.id());   // 화면이 다른 코스에 이 추천을 쓰지 않게
        out.put("items", items);
        if (rain == null || (sea && wind == null)) out.put("note", "날씨 예보를 다 확인하지 못해 겉옷이 필요한지는 판단하지 못했어요.");
        out.put("sampleData", true);
        return out;
    }

    /** 9.0 → "9", 9.5 → "9.5" */
    private static String number(double v) {
        return v == Math.floor(v) ? String.valueOf((long) v) : String.valueOf(v);
    }

    private Map<String, String> item(String gearId, String reason) {
        return Map.of("gearId", gearId, "reason", reason);
    }
}
