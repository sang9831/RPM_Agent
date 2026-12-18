package com.rpm.jejurun.course.util;

import java.util.List;

public final class GeoUtils {

    private GeoUtils() {}

    public static double haversineKm(double lat1, double lng1, double lat2, double lng2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLng = Math.toRadians(lng2 - lng1);
        double h = Math.pow(Math.sin(dLat / 2), 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) * Math.pow(Math.sin(dLng / 2), 2);
        return 6371 * 2 * Math.asin(Math.sqrt(h));
    }

    /** 경로 위 점 중 (lat,lng)에 가장 가까운 점의 인덱스 */
    public static int nearestIndex(List<double[]> route, double lat, double lng) {
        int best = 0;
        double bestKm = Double.MAX_VALUE;
        for (int i = 0; i < route.size(); i++) {
            double km = haversineKm(lat, lng, route.get(i)[0], route.get(i)[1]);
            if (km < bestKm) {
                bestKm = km;
                best = i;
            }
        }
        return best;
    }

    /** 경로 선분까지의 최단 거리 (#78). 점 사이가 넓어도 선 위의 가장 가까운 곳으로 잼. DB를 쓰면 코스 거리는 CourseRepository.distancesKm(ST_Distance) */
    public static double nearestKm(List<double[]> route, double lat, double lng) {
        if (route.isEmpty()) return Double.MAX_VALUE;
        double best = haversineKm(lat, lng, route.get(0)[0], route.get(0)[1]);
        double kx = Math.cos(Math.toRadians(lat));   // 짧은 선분이라 평면으로 근사해 투영
        for (int i = 1; i < route.size(); i++) {
            double[] a = route.get(i - 1), b = route.get(i);
            double ax = (a[1] - lng) * kx, ay = a[0] - lat;
            double vx = (b[1] - a[1]) * kx, vy = b[0] - a[0];
            double len = vx * vx + vy * vy;
            double t = len == 0 ? 0 : Math.max(0, Math.min(1, -(ax * vx + ay * vy) / len));
            best = Math.min(best, haversineKm(lat, lng, a[0] + t * (b[0] - a[0]), a[1] + t * (b[1] - a[1])));
        }
        return best;
    }
}
