package com.rpm.jejurun.agent.tools;

import com.rpm.jejurun.agent.AgentTool;
import com.rpm.jejurun.weather.WeatherService;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

@Component
public class GetSunTimesTool implements AgentTool {

    private final WeatherService weather;

    public GetSunTimesTool(WeatherService weather) {
        this.weather = weather;
    }

    @Override public String name() { return "get_sun_times"; }

    @Override public String description() {
        return "날짜별 제주 일출·일몰 시각을 가져온다. '아침에', '일출 보며', '일몰', '퇴근하고'처럼 시간대가 나오면 부른다.";
    }

    @Override public Map<String, Object> properties() {
        return Map.of("date", AgentTool.prop("string", "날짜 YYYY-MM-DD"));
    }

    @Override public List<String> required() { return List.of("date"); }

    @Override public Object execute(Map<String, Object> input) {
        return weather.sunTimes(AgentTool.str(input, "date", null));
    }
}
