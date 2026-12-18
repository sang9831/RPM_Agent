package com.rpm.jejurun.agent.dto;

import com.rpm.jejurun.course.domain.Course;
import com.rpm.jejurun.course.repository.CourseRepository;
import tools.jackson.databind.json.JsonMapper;

import java.util.*;

/**
 * 직전 턴 요약 (#20). 서버는 대화 상태를 들고 있지 않아서, 이 요약을 결과에 담아 보내면
 * 화면이 assistant 메시지 뒤에 붙여 다음 요청 history로 돌려줍니다.
 * 그래서 AI가 "조금 더 짧게", "아까 2번", "아니 바다 말고"를 직전 코스·조건 기준으로 처리할 수 있습니다.
 *
 * <p>AI 문장이 아니라 도구 입력·결과로만 만듭니다 (지어낸 값이 섞이지 않도록).
 */
public final class ConversationContext {

    public static final String HEADER = "[직전 추천 요약 · 서버가 붙임]";

    /** 요약에 넣는 도구 입력 (경로 좌표처럼 긴 값은 빼고) */
    private static final List<String> INPUT_TOOLS = List.of("geocode_place", "get_weather", "search_courses", "cut_route", "find_station",
            "draft_gear_drop");

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private ConversationContext() {}

    public static String summarize(List<AgentResult.Recommendation> recs, Map<String, Map<String, Object>> toolInputs,
                                   Map<String, Object> toolOutputs, CourseRepository courses) {
        List<String> lines = new ArrayList<>();
        Map<?, ?> segments = toolOutputs.get("cut_route") instanceof Map<?, ?> m && m.get("segments") instanceof Map<?, ?> s ? s : Map.of();

        if (!recs.isEmpty()) {
            lines.add("화면 카드 (번호 순서):");
            for (int i = 0; i < recs.size(); i++) {
                String id = recs.get(i).courseId();
                String name = courses.findById(id).map(Course::name).orElse(id);
                StringBuilder line = new StringBuilder((i + 1) + ". " + id + " " + name);
                if (segments.get(id) instanceof Map<?, ?> seg) {
                    line.append(" · ").append(seg.get("distanceKm")).append("km");
                    if (Boolean.TRUE.equals(seg.get("roundTrip"))) line.append(" 왕복");
                    if (seg.get("coastRatio") != null) line.append(" · 바다 비율 ").append(seg.get("coastRatio"));
                    if (seg.get("start") instanceof double[] st) {
                        line.append(String.format(" · 출발점 %.5f,%.5f", st[0], st[1]));
                    }
                } else {
                    line.append(" · 코스 전체");
                }
                lines.add(line.toString());
            }
        }
        if (toolOutputs.get("geocode_place") instanceof Map<?, ?> g && g.get("lat") != null) {
            lines.add("기준 위치: " + Optional.ofNullable(g.get("name")).orElse(g.get("query")) + " (" + g.get("lat") + ", " + g.get("lng") + ")");
        }
        for (String tool : INPUT_TOOLS) {
            Map<String, Object> in = toolInputs.get(tool);
            if (in == null || in.isEmpty()) continue;
            Map<String, Object> shown = new LinkedHashMap<>(in);
            if ("cut_route".equals(tool) || "find_station".equals(tool)) shown.remove("courseIds");
            lines.add(tool + " 입력: " + MAPPER.writeValueAsString(shown));
        }
        if (toolOutputs.containsKey("draft_gear_drop")) lines.add("기어 드롭 초안을 만들었음 (아직 신청 전)");
        else if (toolOutputs.containsKey("suggest_gear")) lines.add("장비 추천을 했음");

        return lines.isEmpty() ? null : HEADER + "\n" + String.join("\n", lines);
    }
}
