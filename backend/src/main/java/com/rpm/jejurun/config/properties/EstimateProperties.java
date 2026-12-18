package com.rpm.jejurun.config.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 예상 시간 계산과 구간 고르기 기준값 (#17, 기획서 "예상 시간 계산"). 값이 없으면 아래 기본값.
 * 달리기 기본 페이스는 app.default-pace-min-per-km.
 */
@ConfigurationProperties(prefix = "app.estimate")
public record EstimateProperties(
        Double walkPaceMinPerKm,      // 걷기 페이스 (15분/km)
        Double minutesPer100mClimb,   // 오르막 100m마다 더하는 분 (8분)
        Double roughSurfaceFactor,    // TRAIL·ROCKY 노면 배수 (1.15)
        Double rangeRatio,            // 예상 시간 범위 ±비율 (0.10)
        Integer coastNearM,           // 이 거리 안이면 "바다 가까이" (300m)
        Double coastWeightKm          // preferCoast일 때 해안 비율 100%를 위해 더 갈 수 있는 진입 거리 (3km)
) {
    public EstimateProperties {
        if (walkPaceMinPerKm == null) walkPaceMinPerKm = 15.0;
        if (minutesPer100mClimb == null) minutesPer100mClimb = 8.0;
        if (roughSurfaceFactor == null) roughSurfaceFactor = 1.15;
        if (rangeRatio == null) rangeRatio = 0.10;
        if (coastNearM == null) coastNearM = 300;
        if (coastWeightKm == null) coastWeightKm = 3.0;
    }

    public static EstimateProperties defaults() {
        return new EstimateProperties(null, null, null, null, null, null);
    }
}
