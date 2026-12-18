package com.rpm.jejurun.agent.tools;

import java.util.List;
import java.util.Map;

/** 에이전트가 부를 수 있는 도구 하나. 구현체는 @Component로 등록하면 ToolRegistry가 자동으로 모읍니다. */
public interface AgentTool {

    String name();

    /** 언제 쓰는 도구인지 Claude가 판단할 수 있게 구체적으로 적습니다. */
    String description();

    /** JSON Schema properties (이름 → 스키마) */
    Map<String, Object> properties();

    List<String> required();

    /** 결과는 JSON으로 직렬화되어 tool_result로 넘어갑니다. */
    Object execute(Map<String, Object> input);

    // ---- 입력 읽기 도우미 ----

    static String str(Map<String, Object> in, String key, String def) {
        Object v = in.get(key);
        return v == null ? def : v.toString();
    }

    static Double num(Map<String, Object> in, String key, Double def) {
        Object v = in.get(key);
        return v instanceof Number n ? n.doubleValue() : def;
    }

    static boolean bool(Map<String, Object> in, String key, boolean def) {
        Object v = in.get(key);
        return v instanceof Boolean b ? b : def;
    }

    @SuppressWarnings("unchecked")
    static List<String> strList(Map<String, Object> in, String key) {
        Object v = in.get(key);
        return v instanceof List<?> l ? (List<String>) l : List.of();
    }

    static Map<String, Object> prop(String type, String description) {
        return Map.of("type", type, "description", description);
    }

    static Map<String, Object> enumProp(String description, String... values) {
        return Map.of("type", "string", "enum", List.of(values), "description", description);
    }
}
