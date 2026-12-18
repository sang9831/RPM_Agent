package com.rpm.jejurun.agent.tools;

import com.rpm.jejurun.agent.tools.AgentTool;
import com.rpm.jejurun.course.domain.Course;
import com.rpm.jejurun.course.repository.CourseRepository;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * 조건으로 38개 코스에서 후보를 찾습니다 (#15).
 *
 * 좌표를 주면 코스 경로 위 가장 가까운 지점까지의 직선거리로 고릅니다 (기획서 "근처 코스가 없을 때").
 *  - 3km 이내: NEAR (그대로 추천)
 *  - 3~15km: FAR (추천하되 거리를 알림)
 *  - 요청 반경 안에 없으면 서버가 15km까지 한 번 넓혀 봄 (widenedToKm). 도구 호출 수를 줄이려고
 *  - 15km 안에도 없으면 courses는 비우고 가장 가까운 1~2개를 nearest로 (지어내지 않고 거리와 함께 제안)
 * 결과가 없으면 어느 조건을 빼면 몇 개가 나오는지 relax로 알려 줍니다 (사용자 조건을 마음대로 바꾸지 않고 물어보도록).
 */
@Component
public class SearchCoursesTool implements AgentTool {

    private static final List<String> CLIMB_ORDER = List.of("LOW", "MID", "HIGH");
    static final double NEAR_KM = 3.0;
    static final double MAX_KM = 15.0;

    private final CourseRepository courses;

    public SearchCoursesTool(CourseRepository courses) {
        this.courses = courses;
    }

    @Override public String name() { return "search_courses"; }

    @Override public String description() {
        return "코스 유형·지역·오르막·섬 포함 여부로 등록된 코스 후보를 찾는다. lat/lng를 주면 코스 경로 위 가장 가까운 지점까지의 직선거리(distanceKm)와 "
                + "distanceBand(NEAR=3km 이내, FAR=3~15km)를 주고 가까운 순으로 정렬한다. 반경 안에 없으면 서버가 15km까지 넓혀 본다(widenedToKm). "
                + "15km 안에도 없으면 courses는 비고 nearest에 가장 가까운 코스와 거리가 온다. 결과가 없으면 relax에 조건을 하나 뺐을 때의 후보 수가 온다.";
    }

    @Override public Map<String, Object> properties() {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("types", Map.of("type", "array", "items", Map.of("type", "string", "enum", List.of("SEA", "FOREST", "ISLAND")),
                "description", "코스 유형. 비우면 전체"));
        p.put("region", AgentTool.enumProp("지역. CHUJA는 추자도(제주항에서 배로 1~2시간). 좌표가 있으면 보통 비워 둠", "JEJU_EAST", "JEJU_WEST", "SEOGWIPO_EAST", "SEOGWIPO_WEST", "CHUJA"));
        p.put("maxClimb", AgentTool.enumProp("허용하는 최대 오르막 정도. km당 오르막 기준 LOW=평탄(10m 미만), MID=조금(10~25m), HIGH=많음(25m 이상)", "LOW", "MID", "HIGH"));
        p.put("includeIsland", AgentTool.prop("boolean", "섬 코스(우도·가파도·추자도) 포함 여부. 사용자가 원할 때만 true"));
        p.put("lat", AgentTool.prop("number", "기준 위치 위도 (geocode_place 결과)"));
        p.put("lng", AgentTool.prop("number", "기준 위치 경도"));
        p.put("radiusKm", AgentTool.prop("number", "검색 반경 km (기본 3, 최대 15)"));
        return p;
    }

    @Override public List<String> required() { return List.of(); }

    /** 검색 조건 */
    record Query(List<String> types, String region, String maxClimb, boolean includeIsland) {
        boolean matches(Course c) {
            if (!includeIsland && "ISLAND".equals(c.type())) return false;
            if (!types.isEmpty() && !types.contains(c.type())) return false;
            if (region != null && !region.equals(c.region())) return false;
            return CLIMB_ORDER.indexOf(c.tags().climb()) <= CLIMB_ORDER.indexOf(maxClimb);
        }
    }

    @Override public Object execute(Map<String, Object> input) {
        String region = AgentTool.str(input, "region", null);
        // 추자도를 지역으로 고른 것 자체가 섬 코스를 원한다는 뜻
        Query q = new Query(AgentTool.strList(input, "types"), region, AgentTool.str(input, "maxClimb", "HIGH"),
                AgentTool.bool(input, "includeIsland", false) || "CHUJA".equals(region));
        Double lat = AgentTool.num(input, "lat", null);
        Double lng = AgentTool.num(input, "lng", null);
        boolean located = lat != null && lng != null;
        Map<String, Double> km = located ? courses.distancesKm(lat, lng) : null;   // 코스별 거리. 위치가 없으면 null
        double radius = Math.min(MAX_KM, AgentTool.num(input, "radiusKm", NEAR_KM));

        Map<String, Object> out = new LinkedHashMap<>();
        List<Map<String, Object>> found = search(q, km, radius);
        if (found.isEmpty() && located && radius < MAX_KM) {
            found = search(q, km, MAX_KM);
            if (!found.isEmpty()) out.put("widenedToKm", MAX_KM);
        }
        out.put("count", found.size());
        out.put("courses", found);
        if (!found.isEmpty()) return out;

        if (located) {
            // 조건은 맞지만 15km 밖인 코스 중 가까운 2개
            List<Map<String, Object>> nearest = search(q, km, Double.MAX_VALUE).stream().limit(2).toList();
            if (!nearest.isEmpty()) {
                out.put("nearest", nearest);
                out.put("message", "15km 안에 조건에 맞는 등록 코스가 없어요. nearest는 가장 가까운 코스예요");
            }
        }
        out.put("relax", relax(q, km, located ? MAX_KM : Double.MAX_VALUE));
        return out;
    }

    private List<Map<String, Object>> search(Query q, Map<String, Double> distances, double radius) {
        List<Map<String, Object>> result = new ArrayList<>();
        for (Course c : courses.findAll()) {
            if (!q.matches(c)) continue;
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", c.id());
            item.put("name", c.name());
            item.put("type", c.type());
            item.put("region", c.region());
            item.put("lengthKm", c.lengthKm());
            if (distances != null) {
                double km = distances.getOrDefault(c.id(), Double.MAX_VALUE);
                if (km > radius) continue;
                item.put("distanceKm", Math.round(km * 10) / 10.0);
                if (km <= MAX_KM) item.put("distanceBand", km <= NEAR_KM ? "NEAR" : "FAR");
            }
            // 데이터 이상 코스는 빼지 않고 주의 문구를 같이 넘김 (올레 7코스 공사 우회, 둘레길 3구간)
            if (Boolean.TRUE.equals(c.routeIncomplete())) item.put("routeIncomplete", true);
            if (c.notice() != null) item.put("notice", c.notice());
            item.put("tags", c.tags());
            result.add(item);
        }
        if (distances != null) {
            result.sort(Comparator.comparingDouble(m -> (double) m.get("distanceKm")));
        }
        return result;
    }

    /** 조건을 하나씩 뺐을 때 반경 안 후보 수 (0개인 건 뺌) */
    private List<Map<String, Object>> relax(Query q, Map<String, Double> distances, double radius) {
        Map<String, Query> options = new LinkedHashMap<>();
        if (!q.types().isEmpty()) options.put("types", new Query(List.of(), q.region(), q.maxClimb(), q.includeIsland()));
        if (q.region() != null) options.put("region", new Query(q.types(), null, q.maxClimb(), q.includeIsland()));
        if (!"HIGH".equals(q.maxClimb())) options.put("maxClimb", new Query(q.types(), q.region(), "HIGH", q.includeIsland()));
        if (!q.includeIsland()) {   // 섬 코스는 유형도 ISLAND라 유형을 골랐으면 같이 넣음
            List<String> withIsland = new ArrayList<>(q.types());
            if (!withIsland.isEmpty()) withIsland.add("ISLAND");
            options.put("includeIsland", new Query(withIsland, q.region(), q.maxClimb(), true));
        }

        List<Map<String, Object>> out = new ArrayList<>();
        options.forEach((drop, relaxed) -> {
            List<Map<String, Object>> r = search(relaxed, distances, radius);
            if (r.isEmpty()) return;
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("change", drop);
            m.put("count", r.size());
            m.put("examples", r.stream().limit(2).map(x -> x.get("name") + (x.containsKey("distanceKm") ? " (" + x.get("distanceKm") + "km)" : "")).toList());
            out.add(m);
        });
        return out;
    }
}
