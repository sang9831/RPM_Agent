package com.rpm.jejurun.course;

import java.util.List;

/** 공공데이터(길관광정보 CSV) + GPX + 직접 분류한 태그로 만든 코스 한 개. */
public record Course(
        String id,
        String name,
        String category,   // OLLE / DULLE
        String type,       // SEA / FOREST / ISLAND
        String region,     // JEJU_EAST / JEJU_WEST / SEOGWIPO_EAST / SEOGWIPO_WEST / CHUJA(추자도)
        double lengthKm,
        int walkMinutes,
        Place start,
        Place end,
        List<String> waypoints,
        Tags tags,
        String gpx,
        List<double[]> route,
        String notice,             // 화면에 그대로 보여 줄 데이터 주의 문구 (없으면 null)
        Boolean routeIncomplete,   // GPX 경로에 빈 구간이 있으면 true, 없으면 null (올레 7코스 공사 우회)
        String missingSection,     // 비어 있는 구간 설명
        String dataCheckedAt,      // 데이터 확인 날짜 YYYY-MM-DD
        String sourceUrl           // 출처
) {
    public record Place(String name, double lat, double lng) {}

    public record Tags(
            String climb,              // LOW / MID / HIGH
            String coast,              // EAST / WEST / null
            List<String> seasons,      // SPRING / SUMMER / AUTUMN / WINTER
            String surface,            // PAVED / ROCKY / TRAIL
            boolean carTraffic,
            boolean lateAfternoonCaution,
            List<String> sights
    ) {}
}
