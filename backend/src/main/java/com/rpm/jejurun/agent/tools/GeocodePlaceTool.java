package com.rpm.jejurun.agent.tools;

import com.rpm.jejurun.agent.AgentTool;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/** 장소 이름 → 좌표. TODO: 카카오 로컬 키워드 검색 API 연동 (KAKAO_REST_API_KEY) */
@Component
public class GeocodePlaceTool implements AgentTool {

    // 예시 좌표 (대략값)
    private static final Map<String, double[]> SAMPLE = Map.of(
            "애월", new double[]{33.4630, 126.3100},
            "한림", new double[]{33.4120, 126.2600},
            "협재", new double[]{33.3940, 126.2390},
            "성산", new double[]{33.4580, 126.9420},
            "서귀포", new double[]{33.2540, 126.5600},
            "제주시", new double[]{33.4996, 126.5312}
    );

    @Override public String name() { return "geocode_place"; }

    @Override public String description() {
        return "제주 안의 지역 이름이나 숙소·명소 이름을 위도·경도 좌표로 바꾼다. 사용자가 '애월 근처', '○○호텔에서'처럼 장소를 말했을 때 search_courses 전에 쓴다.";
    }

    @Override public Map<String, Object> properties() {
        return Map.of("query", AgentTool.prop("string", "장소 이름 (예: 애월, 협재해수욕장, 숙소 이름)"));
    }

    @Override public List<String> required() { return List.of("query"); }

    @Override public Object execute(Map<String, Object> input) {
        String q = AgentTool.str(input, "query", "");
        return SAMPLE.entrySet().stream()
                .filter(e -> q.contains(e.getKey()))
                .findFirst()
                .<Object>map(e -> Map.of("query", q, "lat", e.getValue()[0], "lng", e.getValue()[1], "found", true))
                .orElse(Map.of("query", q, "found", false));
    }
}
