package com.rpm.jejurun.course.domain;

import java.util.List;

/** 공공데이터(길관광정보 CSV) + GPX + 직접 분류한 태그로 만든 코스 한 개. */
public record Course(
        String id,
        String name,               // 화면용 짧은 이름 (예: 올레 15-B코스)
        String officialName,       // 공공데이터 CSV의 길명
        String category,           // OLLE / DULLE
        String type,               // SEA / FOREST / ISLAND
        String region,             // JEJU_EAST / JEJU_WEST / SEOGWIPO_EAST / SEOGWIPO_WEST / CHUJA(추자도)
        double lengthKm,           // 공공데이터 총길이 (거리 필터·예상 시간 기준)
        int walkMinutes,
        Place start,
        Place end,
        List<String> waypoints,
        String description,        // 공공데이터 길 소개 (AI 소개글 재료)
        Tags tags,
        Double gpxKm,              // GPX 경로 길이 (지도·구간 자르기 기준)
        Integer elevationGainM,    // GPX 누적 오르막 (m)
        String gpx,
        List<double[]> route,
        List<Integer> routeEle,    // route 지점별 스무딩한 고도 m (구간 오르막 계산). 없으면 null
        List<Integer> routeCoastM, // route 지점별 해안선까지 거리 m, 3000에서 자름 (© OpenStreetMap contributors, ODbL)
        List<Landmark> landmarks,  // 경로 근처 이름 있는 지점 (#78, © OpenStreetMap contributors, ODbL). 없으면 null
        List<double[]> toilets,    // 경로 150m 안 화장실 [위도, 경도] (#78, 위와 같은 출처). 없으면 null
        String lengthNote,         // lengthKm와 gpxKm가 10% 넘게 다를 때 처리 기록 (없으면 null)
        String dataCheckedAt,      // 데이터 확인 날짜 YYYY-MM-DD
        String sourceUrl,          // 출처
        Boolean routeIncomplete,   // GPX 경로에 빈 구간이 있으면 true, 없으면 null (올레 7코스 공사 우회)
        String missingSection,     // 비어 있는 구간 설명
        String notice,             // 화면에 그대로 보여 줄 데이터 주의 문구 (없으면 null)
        String intro,              // AI가 미리 쓴 소개글 3~4문장 (data/course_intros.json, #26). 없으면 null
        List<ScenicPoint> scenicPoints  // AI가 고른 경관 포인트. 이름은 경유지·볼거리 태그에 있는 것만. 없으면 null
) {
    public record Place(String name, double lat, double lng) {}

    /** 경로 근처 지점. waypoint: 공공데이터 경유지 이름과 맞으면 true */
    public record Landmark(String name, double lat, double lng, boolean waypoint) {}

    /** 경관 포인트: 이름(경유지·볼거리 태그 중 하나)과 한 문장 설명 */
    public record ScenicPoint(String name, String note) {}

    /** 차량 통행 구간. OpenStreetMap 도로와 GPX를 겹쳐 구함 (© OpenStreetMap contributors, ODbL) */
    public record CarSection(double fromKm, double toKm, String road) {}

    public record Tags(
            String climb,              // LOW 평탄 / MID 조금 / HIGH 많음 (km당 오르막 10m·25m 기준)
            String coast,              // EAST / WEST / null
            List<String> seasons,      // SPRING / SUMMER / AUTUMN / WINTER
            String surface,            // PAVED / ROCKY / TRAIL
            boolean carTraffic,
            List<CarSection> carSections,  // 차도 위를 달리는 구간 (GPX 경로 기준 km). 없으면 빈 목록
            boolean lateAfternoonCaution,
            List<String> sights
    ) {}
}
