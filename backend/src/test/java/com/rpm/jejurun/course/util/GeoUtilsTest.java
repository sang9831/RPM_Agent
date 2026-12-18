package com.rpm.jejurun.course.util;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class GeoUtilsTest {

    @Test
    void 같은_점이면_거리는_0() {
        assertThat(GeoUtils.haversineKm(33.4136, 126.265, 33.4136, 126.265)).isZero();
    }

    @Test
    void 위도_1도는_약_111km() {
        // 지구 반지름 6371km 기준 2πR/360 = 111.195km
        assertThat(GeoUtils.haversineKm(33.0, 126.5, 34.0, 126.5)).isCloseTo(111.195, within(0.01));
    }

    @Test
    void 거리는_방향과_상관없이_같다() {
        double ab = GeoUtils.haversineKm(33.4996, 126.5312, 33.2541, 126.5600);
        double ba = GeoUtils.haversineKm(33.2541, 126.5600, 33.4996, 126.5312);
        assertThat(ab).isEqualTo(ba);
    }

    @Test
    void 제주시청에서_서귀포시청까지_약_27km() {
        // 제주시청(33.4996, 126.5312) ↔ 서귀포시청(33.2541, 126.5600), 지도 직선거리 약 27.4km
        assertThat(GeoUtils.haversineKm(33.4996, 126.5312, 33.2541, 126.5600)).isBetween(27.0, 28.0);
    }

    @Test
    void 경로에서_가장_가까운_점의_인덱스를_찾는다() {
        List<double[]> route = List.of(
                new double[]{33.3317, 126.2618},
                new double[]{33.3700, 126.2400},
                new double[]{33.3940, 126.2390},
                new double[]{33.4136, 126.2650});
        assertThat(GeoUtils.nearestIndex(route, 33.3950, 126.2380)).isEqualTo(2);
        assertThat(GeoUtils.nearestIndex(route, 33.3300, 126.2600)).isZero();
    }

    @Test
    void 점이_아니라_선분까지의_거리() {   // #78
        List<double[]> route = List.of(new double[]{33.40, 126.50}, new double[]{33.42, 126.50});   // 점 사이 2.2km
        assertThat(GeoUtils.nearestKm(route, 33.40, 126.50)).isZero();
        assertThat(GeoUtils.nearestKm(route, 33.41, 126.50)).as("두 점 가운데").isCloseTo(0, within(0.001));
        double side = GeoUtils.haversineKm(33.41, 126.50, 33.41, 126.51);
        assertThat(GeoUtils.nearestKm(route, 33.41, 126.51)).as("옆").isCloseTo(side, within(0.001));
        assertThat(GeoUtils.nearestKm(route, 33.43, 126.50)).as("끝을 지나면 끝점까지").isCloseTo(1.112, within(0.001));
        assertThat(GeoUtils.nearestKm(List.of(new double[]{33.40, 126.50}), 33.41, 126.50)).isCloseTo(1.112, within(0.001));
    }

    @Test
    void 빈_경로면_무한히_먼_것으로_본다() {
        assertThat(GeoUtils.nearestKm(List.of(), 33.4, 126.5)).isEqualTo(Double.MAX_VALUE);
    }
}
