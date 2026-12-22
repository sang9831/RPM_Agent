package com.rpm.jejurun.agent.tools;

import com.rpm.jejurun.agent.tools.AgentTool;
import com.rpm.jejurun.weather.service.WeatherService;
import com.rpm.jejurun.weather.service.WeatherWarningService;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class GetWeatherTool implements AgentTool {

    private final WeatherService weather;
    private final WeatherWarningService warnings;

    public GetWeatherTool(WeatherService weather, WeatherWarningService warnings) {
        this.weather = weather;
        this.warnings = warnings;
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
        double lat = AgentTool.num(input, "lat", 33.38);
        double lng = AgentTool.num(input, "lng", 126.55);
        String datetime = AgentTool.str(input, "datetime", null);
        Map<String, Object> out = new LinkedHashMap<>(weather.forecast(lat, lng, datetime));
        // 기상특보는 예보와 따로 지금 발효 중인지 확인. warning=true면 AgentService가 추천을 멈춤
        out.putAll(warnings.check(lat, lng, datetime));
        return out;
    }
}
