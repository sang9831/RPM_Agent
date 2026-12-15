package com.rpm.jejurun.agent.tools;

import com.rpm.jejurun.agent.AgentTool;
import com.rpm.jejurun.weather.WeatherService;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

@Component
public class GetWeatherTool implements AgentTool {

    private final WeatherService weather;

    public GetWeatherTool(WeatherService weather) {
        this.weather = weather;
    }

    @Override public String name() { return "get_weather"; }

    @Override public String description() {
        return "지정한 위치·시각의 기온, 풍속, 강수확률, 하늘 상태와 기상특보 여부를 가져온다. 코스를 고르기 전에 먼저 부른다. 예보는 약 3일 뒤까지만 있다.";
    }

    @Override public Map<String, Object> properties() {
        return Map.of(
                "lat", AgentTool.prop("number", "위도"),
                "lng", AgentTool.prop("number", "경도"),
                "datetime", AgentTool.prop("string", "출발 예정 시각 ISO-8601 (예: 2026-12-16T07:00)")
        );
    }

    @Override public List<String> required() { return List.of("lat", "lng", "datetime"); }

    @Override public Object execute(Map<String, Object> input) {
        return weather.forecast(
                AgentTool.num(input, "lat", 33.38),
                AgentTool.num(input, "lng", 126.55),
                AgentTool.str(input, "datetime", null));
    }
}
