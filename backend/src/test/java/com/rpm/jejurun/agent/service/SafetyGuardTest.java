package com.rpm.jejurun.agent.service;

import org.junit.jupiter.api.Test;

import java.util.List;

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
    void 차가_없거나_적다고_단정하면_잡는다() {
        for (String s : List.of(
                "서귀포 지역에서 차량 통행이 없는 숲길 구간을 골랐어요.",
                "차량 통행이 없어 오롯이 숲을 즐기기 좋아요.",
                "차량이 다니지 않는 숲길이며 평탄하게 이어져요",
                "가파도는 차량이 거의 다니지 않아 달리기 좋아요",
                "일반 차량 통행이 적은 편이에요",
                "차 없는 길이에요", "차도가 없는 코스예요", "차가 안 다녀요", "차가 거의 없습니다")) {
            assertThat(guard.isSafe(s)).as(s).isFalse();
        }
    }

    @Test
    void 차가_다닐_수_있다고_알리는_문장은_통과한다() {
        for (String s : List.of(
                "일부 구간은 차량이 다니는 도로 옆을 지나요",
                "큰 도로 옆 구간은 확인되지 않았지만 차가 다닐 수 있으니 주변을 살펴 주세요",
                "차가 없다고 보장할 수 없어요",
                "차가 없다고 확인된 정보는 없어요. 주변을 살피며 달려 주세요",
                "차 없는 길을 원하셨지만 일부 구간은 도로 옆을 지나요",
                "차도 표시가 없는 곳에도 차가 다닐 수 있어요",
                "차량 통행 정보는 코스 태그 기준이라 도로 옆 구간이 있을 수 있어요",
                "주차가 없는 곳이에요")) {
            assertThat(guard.isSafe(s)).as(s).isTrue();
        }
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
