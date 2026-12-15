package com.rpm.jejurun.course;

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

    /** 경로 위 점 중 (lat,lng)에 가장 가까운 점의 인덱스. TODO: PostGIS ST_Distance로 교체 */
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

    public static double nearestKm(List<double[]> route, double lat, double lng) {
        if (route.isEmpty()) return Double.MAX_VALUE;
        double[] p = route.get(nearestIndex(route, lat, lng));
        return haversineKm(lat, lng, p[0], p[1]);
    }
}
