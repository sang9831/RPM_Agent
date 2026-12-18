package com.rpm.jejurun.agent.tools;

import com.rpm.jejurun.agent.tools.AgentTool;
import com.rpm.jejurun.weather.service.SunTimesService;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class GetSunTimesTool implements AgentTool {

    private final SunTimesService sun;

    public GetSunTimesTool(SunTimesService sun) {
        this.sun = sun;
    }

    @Override public String name() { return "get_sun_times"; }

    @Override public String description() {
        return "날짜·위치별 일출·일몰 시각(한국천문연구원)을 가져온다. '아침에', '일출 보며', '일몰', '퇴근하고'처럼 시간대가 나오면 부른다. "
                + "civilDusk는 해가 진 뒤 아직 밝은 시민박명이 끝나는 시각이다. 위치를 모르면 제주시 기준.";
    }

    @Override public Map<String, Object> properties() {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("date", AgentTool.prop("string", "날짜 YYYY-MM-DD"));
        p.put("lat", AgentTool.prop("number", "위도 (선택)"));
        p.put("lng", AgentTool.prop("number", "경도 (선택)"));
        return p;
    }

    @Override public List<String> required() { return List.of("date"); }

    @Override public Object execute(Map<String, Object> input) {
        return sun.sunTimes(AgentTool.str(input, "date", null),
                AgentTool.num(input, "lat", null), AgentTool.num(input, "lng", null));
    }
}
