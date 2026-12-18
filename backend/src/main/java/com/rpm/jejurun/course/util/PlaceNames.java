package com.rpm.jejurun.course.util;

import com.rpm.jejurun.course.domain.Course;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** 경로 위 지점에 이름 붙이기 (#78). 코스 시작·종료 지점과 경로 근처 지점(landmarks, © OpenStreetMap contributors)에서 찾음 */
public final class PlaceNames {

    static final double SAME_PLACE_KM = 0.1;   // 이 안이면 그 장소로 봄
    static final double AROUND_KM = 0.5;       // 이 안이면 "○○ 근처"
    static final double WAYPOINT_FIRST_KM = 0.15;   // 이만큼 더 멀어도 공공데이터 경유지 이름을 먼저 씀
    static final double ON_ROUTE_KM = 0.2;     // 구간이 지나는 경유지로 보는 거리

    private PlaceNames() {}

    /** "곽지해수욕장", "곽지해수욕장 근처". 500m 안에 이름 있는 곳이 없으면 null (지어내지 않음) */
    public static String of(Course c, double[] p) {
        for (Course.Place place : List.of(c.start(), c.end())) {
            if (km(p, place.lat(), place.lng()) <= SAME_PLACE_KM) return place.name();
        }
        List<Course.Landmark> all = new ArrayList<>(c.landmarks() != null ? c.landmarks() : List.of());
        for (Course.Place place : List.of(c.start(), c.end())) {
            all.add(new Course.Landmark(place.name(), place.lat(), place.lng(), true));
        }
        Course.Landmark best = all.stream().min(Comparator.comparingDouble(
                l -> km(p, l.lat(), l.lng()) - (l.waypoint() ? WAYPOINT_FIRST_KM : 0))).orElseThrow();
        double d = km(p, best.lat(), best.lng());
        return d <= SAME_PLACE_KM ? best.name() : d <= AROUND_KM ? best.name() + " 근처" : null;
    }

    /** 구간이 지나는 경유지 이름 (지나는 순서대로) */
    public static List<String> along(Course c, List<double[]> segment) {
        if (c.landmarks() == null) return List.of();
        return c.landmarks().stream()
                .filter(l -> l.waypoint() && GeoUtils.nearestKm(segment, l.lat(), l.lng()) <= ON_ROUTE_KM)
                .sorted(Comparator.comparingInt(l -> GeoUtils.nearestIndex(segment, l.lat(), l.lng())))
                .map(Course.Landmark::name).toList();
    }

    private static double km(double[] p, double lat, double lng) {
        return GeoUtils.haversineKm(p[0], p[1], lat, lng);
    }
}
