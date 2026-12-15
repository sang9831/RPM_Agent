package com.rpm.jejurun.agent;

import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 안전 표현 원칙 (RPM 요청) — AI가 쓴 글을 금지 표현 목록으로 한 번 더 검사합니다.
 * 걸리면 대체 문구로 바꿉니다. TODO: 걸린 경우 재생성 옵션
 */
@Component
public class SafetyGuard {

    private static final List<String> FORBIDDEN = List.of(
            "차가 거의 없어 안전",
            "시원하게 달려",
            "밤에 달리기 좋은",
            "야경을 보며 달려",
            "혼자 달려요",
            "바위 위를 달리며",
            "누구나 쉽게",
            "완전히 안전",
            "안전한 코스"
    );

    private static final String FALLBACK =
            "오늘 조건에 맞는 코스예요. 주의할 점을 확인하고 해가 지기 전에 마칠 수 있도록 출발 시간을 정해 주세요.";

    public boolean isSafe(String text) {
        if (text == null) return true;
        return FORBIDDEN.stream().noneMatch(text::contains);
    }

    public String sanitize(String text) {
        return isSafe(text) ? text : FALLBACK;
    }
}
