package com.rpm.jejurun.agent.tools;

import com.rpm.jejurun.agent.tools.AgentTool;
import com.rpm.jejurun.place.PlaceSearchService;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/** 장소 이름 → 좌표 (카카오 로컬 키워드 검색, 제주 범위) */
@Component
public class GeocodePlaceTool implements AgentTool {

    private final PlaceSearchService places;

    public GeocodePlaceTool(PlaceSearchService places) {
        this.places = places;
    }

    @Override public String name() { return "geocode_place"; }

    @Override public String description() {
        return "제주 안의 지역 이름이나 숙소·명소 이름을 위도·경도 좌표로 바꾼다. 사용자가 '애월 근처', '○○호텔에서'처럼 장소를 말했을 때 search_courses 전에 쓴다. "
                + "결과가 여러 개면 가장 맞는 1개(name, address)와 나머지 후보(candidates)를 준다. "
                + "outsideJeju=true면 제주 밖 장소라는 뜻이니 제주 밖은 다루지 않는다고 답한다. found=false면 장소를 다시 물어본다.";
    }

    @Override public Map<String, Object> properties() {
        return Map.of("query", AgentTool.prop("string", "장소 이름 (예: 애월, 협재해수욕장, 숙소 이름)"));
    }

    @Override public List<String> required() { return List.of("query"); }

    @Override public Object execute(Map<String, Object> input) {
        return places.geocode(AgentTool.str(input, "query", ""));
    }
}
