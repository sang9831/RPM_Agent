package com.rpm.jejurun.weather.util;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** 기상청이 공개한 지역별 격자값과 비교 */
class KmaGridTest {

    @Test
    void 서울_종로구() {
        assertThat(KmaGrid.toGrid(37.5729, 126.9794)).containsExactly(60, 127);
    }

    @Test
    void 제주시() {
        assertThat(KmaGrid.toGrid(33.4996, 126.5312)).containsExactly(53, 38);
    }

    @Test
    void 기준점은_43_136() {
        assertThat(KmaGrid.toGrid(38.0, 126.0)).containsExactly(43, 136);
    }
}
