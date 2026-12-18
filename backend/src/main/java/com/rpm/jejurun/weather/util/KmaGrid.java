package com.rpm.jejurun.weather.util;

/**
 * 위경도 → 기상청 단기예보 격자(nx, ny).
 * 기상청 동네예보 격자 변환식 (Lambert Conformal Conic, 격자 5km, 기준점 38N 126E = (43, 136)).
 */
public final class KmaGrid {

    private static final double RE = 6371.00877;   // 지구 반경 km
    private static final double GRID = 5.0;        // 격자 간격 km
    private static final double SLAT1 = 30.0, SLAT2 = 60.0;   // 표준 위도
    private static final double OLON = 126.0, OLAT = 38.0;    // 기준점 경도·위도
    private static final double XO = 43, YO = 136;            // 기준점 격자

    private KmaGrid() {}

    /** @return {nx, ny} */
    public static int[] toGrid(double lat, double lng) {
        double d = Math.PI / 180.0;
        double re = RE / GRID;
        double slat1 = SLAT1 * d, slat2 = SLAT2 * d, olon = OLON * d, olat = OLAT * d;

        double sn = Math.log(Math.cos(slat1) / Math.cos(slat2))
                / Math.log(Math.tan(Math.PI * 0.25 + slat2 * 0.5) / Math.tan(Math.PI * 0.25 + slat1 * 0.5));
        double sf = Math.pow(Math.tan(Math.PI * 0.25 + slat1 * 0.5), sn) * Math.cos(slat1) / sn;
        double ro = re * sf / Math.pow(Math.tan(Math.PI * 0.25 + olat * 0.5), sn);

        double ra = re * sf / Math.pow(Math.tan(Math.PI * 0.25 + lat * d * 0.5), sn);
        double theta = lng * d - olon;
        if (theta > Math.PI) theta -= 2.0 * Math.PI;
        if (theta < -Math.PI) theta += 2.0 * Math.PI;
        theta *= sn;
        int nx = (int) Math.floor(ra * Math.sin(theta) + XO + 0.5);
        int ny = (int) Math.floor(ro - ra * Math.cos(theta) + YO + 0.5);
        return new int[]{nx, ny};
    }
}
