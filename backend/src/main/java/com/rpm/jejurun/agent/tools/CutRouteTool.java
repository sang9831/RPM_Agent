package com.rpm.jejurun.agent.tools;

import com.rpm.jejurun.agent.AgentTool;
import com.rpm.jejurun.config.AppProperties;
import com.rpm.jejurun.course.Course;
import com.rpm.jejurun.course.CourseRepository;
import com.rpm.jejurun.course.GeoUtils;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * GPX 경로에서 원하는 거리만큼 구간을 자른다.
 * 기준 위치를 주면 경로 위 가장 가까운 지점부터 자른다 ("근처"는 GPX 경로 전체로 판단).
 * TODO: 고도 데이터로 오르막 계산, 일몰 시각까지 남은 시간으로 거리 제한
 */
@Component
public class CutRouteTool implements AgentTool {

    private final CourseRepository courses;
    private final AppProperties props;

    public CutRouteTool(CourseRepository courses, AppProperties props) {
        this.courses = courses;
        this.props = props;
    }

    @Override public String name() { return "cut_route"; }

    @Override public String description() {
        return "여러 코스의 GPX 경로에서 원하는 거리만큼 구간을 잘라 경로 좌표, 거리, 예상 러닝 시간을 계산한다. 상위 코스들을 한 번에 넘긴다. roundTrip이면 절반 거리에서 되돌아오는 왕복 구간을 만든다.";
    }

    @Override public Map<String, Object> properties() {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("courseIds", Map.of("type", "array", "items", Map.of("type", "string"), "description", "자를 코스 ID들"));
        p.put("distanceKm", AgentTool.prop("number", "원하는 거리 km"));
        p.put("startLat", AgentTool.prop("number", "출발 기준 위도 (선택)"));
        p.put("startLng", AgentTool.prop("number", "출발 기준 경도 (선택)"));
        p.put("roundTrip", AgentTool.prop("boolean", "왕복 여부 (스테이션 출발 코스는 true)"));
        p.put("paceMinPerKm", AgentTool.prop("number", "사용자 페이스 분/km (모르면 생략)"));
        return p;
    }

    @Override public List<String> required() { return List.of("courseIds", "distanceKm"); }

    @Override public Object execute(Map<String, Object> input) {
        double target = AgentTool.num(input, "distanceKm", 5.0);
        Double lat = AgentTool.num(input, "startLat", null);
        Double lng = AgentTool.num(input, "startLng", null);
        boolean roundTrip = AgentTool.bool(input, "roundTrip", false);
        double pace = AgentTool.num(input, "paceMinPerKm", props.defaultPaceMinPerKm());

        Map<String, Object> segments = new LinkedHashMap<>();
        for (String id : AgentTool.strList(input, "courseIds")) {
            Optional<Course> oc = courses.findById(id);
            if (oc.isEmpty() || oc.get().route().size() < 2) continue;
            List<double[]> route = oc.get().route();

            int from = (lat != null && lng != null) ? GeoUtils.nearestIndex(route, lat, lng) : 0;
            double oneWay = roundTrip ? target / 2 : target;
            List<double[]> seg = new ArrayList<>();
            seg.add(route.get(from));
            double km = 0;
            for (int i = from + 1; i < route.size() && km < oneWay; i++) {
                double[] a = route.get(i - 1), b = route.get(i);
                km += GeoUtils.haversineKm(a[0], a[1], b[0], b[1]);
                seg.add(b);
            }
            if (roundTrip) {
                List<double[]> back = new ArrayList<>(seg);
                Collections.reverse(back);
                seg.addAll(back.subList(1, back.size()));
                km *= 2;
            }
            double rounded = Math.round(km * 10) / 10.0;
            segments.put(id, Map.of(
                    "distanceKm", rounded,
                    "estMinutes", Math.round(rounded * pace),
                    "paceMinPerKm", pace,
                    "roundTrip", roundTrip,
                    "start", seg.get(0),
                    "end", seg.get(seg.size() - 1),
                    "route", seg
            ));
        }
        return Map.of("segments", segments);
    }
}
