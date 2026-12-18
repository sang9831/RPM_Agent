package com.rpm.jejurun.config.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** 추천 점수 규칙 기준값 (#16, 기획서 "추천 점수 규칙"). 값이 없으면 아래 기본값 */
@ConfigurationProperties(prefix = "app.score")
public record ScoreProperties(
        Double strongWindMs,     // 바람 강함 기준 (9 m/s)
        Double rainProb,         // 비 예보 기준 강수확률 (60 %)
        Double hotC,             // 더움 기준 (28 ℃)
        Double shortCourseKm,    // 비 올 때 "짧은 코스" 기준 (10 km 이하)
        Double longCoastKm,      // 더울 때 "그늘 없는 해안 장거리" 기준 (10 km 초과)
        Integer windPoints,      // 강풍 숲길 가점·바다길 감점 (2)
        Integer clearSeaPoints,  // 맑고 바람 약함 바다길 가점 (1)
        Integer rainPavedPoints, // 비 포장 가점 (1)
        Integer rainRoughPoints, // 비 바윗길·흙길 감점 (2)
        Integer rainShortPoints, // 비 짧은 코스 가점 (1)
        Integer hotPoints,       // 더위 숲길 가점·해안 장거리 감점·이른 아침 해안 가점 (1)
        Integer sunPoints,       // 일출 동쪽·일몰 서쪽 해안 가점 (2)
        Integer seasonPoints     // 계절 풍경 가점 (1)
) {
    public ScoreProperties {
        if (strongWindMs == null) strongWindMs = 9.0;
        if (rainProb == null) rainProb = 60.0;
        if (hotC == null) hotC = 28.0;
        if (shortCourseKm == null) shortCourseKm = 10.0;
        if (longCoastKm == null) longCoastKm = 10.0;
        if (windPoints == null) windPoints = 2;
        if (clearSeaPoints == null) clearSeaPoints = 1;
        if (rainPavedPoints == null) rainPavedPoints = 1;
        if (rainRoughPoints == null) rainRoughPoints = 2;
        if (rainShortPoints == null) rainShortPoints = 1;
        if (hotPoints == null) hotPoints = 1;
        if (sunPoints == null) sunPoints = 2;
        if (seasonPoints == null) seasonPoints = 1;
    }

    public static ScoreProperties defaults() {
        return new ScoreProperties(null, null, null, null, null, null, null, null, null, null, null, null, null);
    }
}
