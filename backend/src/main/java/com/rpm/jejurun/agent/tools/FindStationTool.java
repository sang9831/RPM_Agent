package com.rpm.jejurun.agent.tools;

import com.rpm.jejurun.agent.AgentTool;
import com.rpm.jejurun.course.GeoUtils;
import com.rpm.jejurun.rpm.RpmDataRepository;
import com.rpm.jejurun.rpm.RpmDataRepository.Station;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;
import java.util.Map;

@Component
public class FindStationTool implements AgentTool {

    /** 이 거리 안이면 스테이션 출발 코스로 안내 (예시값) */
    private static final double NEAR_KM = 3.0;

    private final RpmDataRepository rpm;

    public FindStationTool(RpmDataRepository rpm) {
        this.rpm = rpm;
    }

    @Override public String name() { return "find_station"; }

    @Override public String description() {
        return "출발점에서 가장 가까운 RPM 러닝 스테이션과 직선거리를 찾는다. 가까우면(near=true) 스테이션 출발 코스로, 멀면 기어 드롭으로 안내한다. 스테이션은 준비 중이며 예시 데이터다.";
    }

    @Override public Map<String, Object> properties() {
        return Map.of(
                "lat", AgentTool.prop("number", "위도"),
                "lng", AgentTool.prop("number", "경도"));
    }

    @Override public List<String> required() { return List.of("lat", "lng"); }

    @Override public Object execute(Map<String, Object> input) {
        double lat = AgentTool.num(input, "lat", 0.0);
        double lng = AgentTool.num(input, "lng", 0.0);
        Station nearest = rpm.stations().stream()
                .min(Comparator.comparingDouble(s -> GeoUtils.haversineKm(lat, lng, s.lat(), s.lng())))
                .orElseThrow();
        double km = Math.round(GeoUtils.haversineKm(lat, lng, nearest.lat(), nearest.lng()) * 10) / 10.0;
        return Map.of("station", nearest, "distanceKm", km, "near", km <= NEAR_KM, "sampleData", true);
    }
}
