package com.rpm.jejurun.agent.tools;

import com.rpm.jejurun.agent.AgentTool;
import com.rpm.jejurun.course.Course;
import com.rpm.jejurun.course.CourseRepository;
import com.rpm.jejurun.course.GeoUtils;
import com.rpm.jejurun.rpm.RpmDataRepository;
import com.rpm.jejurun.rpm.RpmDataRepository.Station;
import com.rpm.jejurun.rpm.RpmDataRepository.StartRoute;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * 가장 가까운 RPM 러닝 스테이션을 찾는다.
 * 코스를 주면 스테이션과 GPX 경로 사이 최단 거리로, 좌표만 주면 직선거리로 near를 판단한다.
 */
@Component
public class FindStationTool implements AgentTool {

    /**
     * 스테이션 출발 코스로 안내하는 기준 거리.
     * 경로까지 1km면 왕복 2km를 더 걸어야 해서 5km 코스에도 부담이 큼. 후보인 올레 14(0.7km), 15-A·15-B(경로 위)만 들어옴.
     */
    static final double NEAR_KM = 1.0;

    private final RpmDataRepository rpm;
    private final CourseRepository courses;

    public FindStationTool(RpmDataRepository rpm, CourseRepository courses) {
        this.rpm = rpm;
        this.courses = courses;
    }

    @Override public String name() { return "find_station"; }

    @Override public String description() {
        return "가장 가까운 RPM 러닝 스테이션을 찾는다. courseIds를 주면 코스 경로까지 최단 거리로, 아니면 lat/lng에서 직선거리로 판단한다. "
                + "near=true면 스테이션 출발 코스(startRoutes: 정해 둔 5km·10km 왕복 구간)로, 멀면 기어 드롭으로 안내한다. "
                + "스테이션 출발 구간은 cut_route에 스테이션 좌표를 startLat/startLng로, roundTrip=true로 넘겨 자른다. 스테이션은 준비 중이며 예시 데이터다.";
    }

    @Override public Map<String, Object> properties() {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("courseIds", Map.of("type", "array", "items", Map.of("type", "string"), "description", "추천 후보 코스 ID들 (권장)"));
        p.put("lat", AgentTool.prop("number", "위도 (코스가 없을 때, 예: 숙소)"));
        p.put("lng", AgentTool.prop("number", "경도 (코스가 없을 때)"));
        return p;
    }

    @Override public List<String> required() { return List.of(); }

    @Override public Object execute(Map<String, Object> input) {
        List<String> ids = AgentTool.strList(input, "courseIds");
        Double lat = AgentTool.num(input, "lat", null);
        Double lng = AgentTool.num(input, "lng", null);
        if (ids.isEmpty() && (lat == null || lng == null)) {
            return Map.of("error", "courseIds 또는 lat/lng가 필요해요");
        }

        Station best = null;
        double bestKm = Double.MAX_VALUE;
        Map<String, Double> perCourse = new LinkedHashMap<>();
        for (Station s : rpm.stations()) {
            if (!ids.isEmpty()) {
                for (String id : ids) {
                    Optional<Course> c = courses.findById(id);
                    if (c.isEmpty() || c.get().route().isEmpty()) continue;
                    double km = GeoUtils.nearestKm(c.get().route(), s.lat(), s.lng());
                    if (km < bestKm) { bestKm = km; best = s; }
                }
            } else {
                double km = GeoUtils.haversineKm(lat, lng, s.lat(), s.lng());
                if (km < bestKm) { bestKm = km; best = s; }
            }
        }
        if (best == null) {
            return Map.of("error", "알 수 없는 코스예요: " + ids);
        }
        Station station = best;
        for (String id : ids) {
            courses.findById(id).filter(c -> !c.route().isEmpty()).ifPresent(c ->
                    perCourse.put(id, round(GeoUtils.nearestKm(c.route(), station.lat(), station.lng()))));
        }

        List<String> nearIds = perCourse.entrySet().stream().filter(e -> e.getValue() <= NEAR_KM).map(Map.Entry::getKey).toList();
        List<StartRoute> routes = station.startRoutes() == null ? List.of()
                : station.startRoutes().stream().filter(r -> ids.isEmpty() || nearIds.contains(r.courseId())).toList();

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("station", station);
        out.put("distanceKm", round(bestKm));
        out.put("near", bestKm <= NEAR_KM);
        out.put("nearKm", NEAR_KM);
        if (!perCourse.isEmpty()) out.put("courseDistanceKm", perCourse);
        out.put("startRoutes", routes);
        out.put("sampleData", true);
        return out;
    }

    private static double round(double km) {
        return Math.round(km * 10) / 10.0;
    }
}
