package com.rpm.jejurun.agent.tools;

import com.rpm.jejurun.agent.AgentTool;
import com.rpm.jejurun.course.Course;
import com.rpm.jejurun.course.CourseRepository;
import com.rpm.jejurun.course.GeoUtils;
import org.springframework.stereotype.Component;

import java.util.*;

/** 조건으로 38개 코스에서 후보 검색. TODO: Supabase + PostGIS ST_Distance */
@Component
public class SearchCoursesTool implements AgentTool {

    private static final List<String> CLIMB_ORDER = List.of("LOW", "MID", "HIGH");

    private final CourseRepository courses;

    public SearchCoursesTool(CourseRepository courses) {
        this.courses = courses;
    }

    @Override public String name() { return "search_courses"; }

    @Override public String description() {
        return "코스 유형·지역·오르막·섬 포함 여부로 등록된 코스 후보를 찾는다. lat/lng와 radiusKm를 주면 코스 경로 위 가장 가까운 지점까지의 직선거리(distanceKm)를 함께 돌려주고 반경 밖 코스는 뺀다. 후보가 없으면 반경을 넓혀 다시 부른다.";
    }

    @Override public Map<String, Object> properties() {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("types", Map.of("type", "array", "items", Map.of("type", "string", "enum", List.of("SEA", "FOREST", "ISLAND")),
                "description", "코스 유형. 비우면 전체"));
        p.put("region", AgentTool.enumProp("지역. CHUJA는 추자도(제주항에서 배로 1~2시간)", "JEJU_EAST", "JEJU_WEST", "SEOGWIPO_EAST", "SEOGWIPO_WEST", "CHUJA"));
        p.put("maxClimb", AgentTool.enumProp("허용하는 최대 오르막 정도. km당 오르막 기준 LOW=평탄(10m 미만), MID=조금(10~25m), HIGH=많음(25m 이상)", "LOW", "MID", "HIGH"));
        p.put("includeIsland", AgentTool.prop("boolean", "섬 코스(우도·가파도·추자도) 포함 여부. 사용자가 원할 때만 true"));
        p.put("lat", AgentTool.prop("number", "기준 위치 위도"));
        p.put("lng", AgentTool.prop("number", "기준 위치 경도"));
        p.put("radiusKm", AgentTool.prop("number", "검색 반경 km (기본 3, 넓힐 때 15)"));
        return p;
    }

    @Override public List<String> required() { return List.of(); }

    @Override public Object execute(Map<String, Object> input) {
        List<String> types = AgentTool.strList(input, "types");
        String region = AgentTool.str(input, "region", null);
        String maxClimb = AgentTool.str(input, "maxClimb", "HIGH");
        // 추자도를 지역으로 고른 것 자체가 섬 코스를 원한다는 뜻
        boolean includeIsland = AgentTool.bool(input, "includeIsland", false) || "CHUJA".equals(region);
        Double lat = AgentTool.num(input, "lat", null);
        Double lng = AgentTool.num(input, "lng", null);
        double radius = AgentTool.num(input, "radiusKm", 3.0);

        List<Map<String, Object>> result = new ArrayList<>();
        for (Course c : courses.findAll()) {
            if (!includeIsland && "ISLAND".equals(c.type())) continue;
            if (!types.isEmpty() && !types.contains(c.type())) continue;
            if (region != null && !region.equals(c.region())) continue;
            if (CLIMB_ORDER.indexOf(c.tags().climb()) > CLIMB_ORDER.indexOf(maxClimb)) continue;

            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", c.id());
            item.put("name", c.name());
            item.put("type", c.type());
            item.put("region", c.region());
            item.put("lengthKm", c.lengthKm());
            item.put("tags", c.tags());
            if (lat != null && lng != null) {
                double km = GeoUtils.nearestKm(c.route(), lat, lng);
                if (km > radius) continue;
                item.put("distanceKm", Math.round(km * 10) / 10.0);
            }
            result.add(item);
        }
        return Map.of("count", result.size(), "courses", result);
    }
}
