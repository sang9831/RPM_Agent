package com.rpm.jejurun.agent.tools;

import com.rpm.jejurun.agent.AgentTool;
import com.rpm.jejurun.course.Course;
import com.rpm.jejurun.course.CourseRepository;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 기어 드롭 전달·회수 장소와 시간 초안. 신청은 하지 않습니다 (사용자가 확인 후 버튼으로). */
@Component
public class DraftGearDropTool implements AgentTool {

    private static final int BUFFER_MINUTES = 30;

    private final CourseRepository courses;

    public DraftGearDropTool(CourseRepository courses) {
        this.courses = courses;
    }

    @Override public String name() { return "draft_gear_drop"; }

    @Override public String description() {
        return "기어 드롭 전달 장소·시간(구간 출발점, 출발 시각)과 회수 장소·시간(구간 도착점, 출발 시각+예상 러닝 시간+여유 시간) 초안을 만든다. 신청은 하지 않는다.";
    }

    @Override public Map<String, Object> properties() {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("courseId", AgentTool.prop("string", "코스 ID"));
        p.put("startTime", AgentTool.prop("string", "출발 시각 ISO-8601 (예: 2026-12-16T07:00)"));
        p.put("runMinutes", AgentTool.prop("number", "cut_route가 계산한 예상 러닝 시간(분)"));
        p.put("deliveryPlace", AgentTool.prop("string", "전달 장소 (생략하면 구간 출발점)"));
        p.put("pickupPlace", AgentTool.prop("string", "회수 장소 (생략하면 구간 도착점)"));
        return p;
    }

    @Override public List<String> required() { return List.of("courseId", "startTime", "runMinutes"); }

    @Override public Object execute(Map<String, Object> input) {
        Course c = courses.findById(AgentTool.str(input, "courseId", "")).orElseThrow();
        LocalDateTime start = LocalDateTime.parse(AgentTool.str(input, "startTime", null));
        long run = AgentTool.num(input, "runMinutes", 60.0).longValue();

        Map<String, Object> draft = new LinkedHashMap<>();
        draft.put("courseId", c.id());
        draft.put("deliveryPlace", AgentTool.str(input, "deliveryPlace", c.start().name()));
        draft.put("deliveryAt", start.toString());
        draft.put("pickupPlace", AgentTool.str(input, "pickupPlace", c.end().name()));
        draft.put("pickupAt", start.plusMinutes(run + BUFFER_MINUTES).toString());
        draft.put("status", "DRAFT");
        draft.put("notice", "신청 요청이며, RPM 확인 후 확정됩니다. (시연용 예시 데이터)");
        return draft;
    }
}
