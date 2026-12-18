package com.rpm.jejurun.agent.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SafetyGuardTest {

    private final SafetyGuard guard = new SafetyGuard();

    @Test
    void 띄어쓰기가_달라도_금지_표현을_잡는다() {
        assertThat(guard.isSafe("해안도로를 시원하게 달려요")).isFalse();
        assertThat(guard.isSafe("시원 하게 달려 보세요")).isFalse();
        assertThat(guard.isSafe("차가 거의 없어서 안전해요")).isFalse();
        assertThat(guard.isSafe("호젓한 숲길을 혼자 달려요")).isFalse();
    }

    @Test
    void 사실로만_쓴_문장은_통과한다() {
        assertThat(guard.isSafe("평탄한 구간이 많아요. 해가 지기 전에 마칠 수 있도록 출발 시간을 정해 주세요.")).isTrue();
        assertThat(guard.isSafe("안전을 보장할 수 없어요")).isTrue();
    }

    @Test
    void 숫자와_단위가_붙은_표현을_잡는다() {
        assertThat(guard.hasNumber("풍속 9m/s")).isTrue();
        assertThat(guard.hasNumber("7km 코스")).isTrue();
        assertThat(guard.hasNumber("12℃라 시원해요")).isTrue();
        assertThat(guard.hasNumber("약 45 분")).isTrue();
        assertThat(guard.hasNumber("바다를 따라 평탄하게 이어져요")).isFalse();
        assertThat(guard.hasNumber("올레 7코스")).isFalse();
    }

    @Test
    void 추천_이유는_금지_표현이나_숫자가_있으면_숫자_없는_대체_문구가_된다() {
        assertThat(guard.sanitizeReason("7km 달리기 좋아요")).doesNotContain("7km");
        assertThat(guard.hasNumber(guard.sanitizeReason("7km 달리기 좋아요"))).isFalse();
        assertThat(guard.sanitizeReason("평탄하게 이어져요")).isEqualTo("평탄하게 이어져요");
    }
}
