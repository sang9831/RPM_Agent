package com.rpm.jejurun.course.util;

import com.rpm.jejurun.course.domain.Course;
import java.util.List;

/** 경로 위 누적 거리와 해안 비율 계산 (#16, #17). cut_route와 score_courses가 같이 씀 */
public final class RouteProfile {

    private RouteProfile() {}

    public static double[] cumulativeKm(List<double[]> route) {
        double[] cum = new double[route.size()];
        for (int i = 1; i < route.size(); i++) {
            double[] a = route.get(i - 1), b = route.get(i);
            cum[i] = cum[i - 1] + GeoUtils.haversineKm(a[0], a[1], b[0], b[1]);
        }
        return cum;
    }

    /** from~to 구간 길이 중 해안선 nearM 안을 지나는 비율. 데이터 없으면 null */
    public static Double coastRatio(Course c, double[] cum, int from, int to, int nearM) {
        List<Integer> d = c.routeCoastM();
        if (d == null || d.size() != c.route().size() || to <= from) return null;
        double near = 0;
        for (int k = from + 1; k <= to; k++) {
            if ((d.get(k - 1) + d.get(k)) / 2.0 <= nearM) near += cum[k] - cum[k - 1];
        }
        double len = cum[to] - cum[from];
        return len > 0 ? near / len : null;
    }

    /**
     * 코스 위 lengthKm 길이 구간 중 해안 비율이 가장 높은 값. 코스가 더 짧으면 코스 전체 비율.
     * "이 코스에서 바다를 보며 N km를 달릴 수 있나"를 코스 전체 type 대신 판단할 때 씀.
     */
    public static Double bestCoastRatio(Course c, double lengthKm, int nearM) {
        List<double[]> route = c.route();
        if (route == null || route.size() < 2) return null;
        double[] cum = cumulativeKm(route);
        int last = route.size() - 1;
        if (lengthKm <= 0 || lengthKm >= cum[last]) return coastRatio(c, cum, 0, last, nearM);
        Double best = null;
        int j = 0;
        for (int i = 0; i < route.size(); i++) {
            while (j < last && cum[j] - cum[i] < lengthKm) j++;
            if (cum[j] - cum[i] < lengthKm - 1e-9) break;
            Double r = coastRatio(c, cum, i, j, nearM);
            if (r != null && (best == null || r > best)) best = r;
        }
        return best;
    }
}
