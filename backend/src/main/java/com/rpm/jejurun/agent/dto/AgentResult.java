package com.rpm.jejurun.agent.dto;

import java.util.List;
import java.util.Map;

/**
 * 에이전트 한 번 실행의 결과. 화면은 recommendations의 코스 ID로 카드와 지도를 그리고,
 * 거리·시간·날씨 같은 숫자는 toolOutputs(도구 결과)로 채웁니다. AI 문장에는 숫자를 넣지 않습니다.
 */
public record AgentResult(
        Status status,
        String reply,
        List<String> assumptions,
        List<Recommendation> recommendations,
        Map<String, Object> toolOutputs,
        List<String> trace,
        Ask ask,            // 무엇을 되묻는지 (#29). 화면이 지역·카드 번호 버튼을 보여 줌. 버튼으로 답할 질문이 아니면 null
        String context      // 직전 추천·조건 요약 (#20). 화면이 assistant 메시지에 붙여 다음 history로 보냄. 없으면 null
) {
    public AgentResult(Status status, String reply, List<String> assumptions, List<Recommendation> recommendations,
                       Map<String, Object> toolOutputs, List<String> trace) {
        this(status, reply, assumptions, recommendations, toolOutputs, trace, null, null);
    }

    public AgentResult withContext(String context) {
        return new AgentResult(status, reply, assumptions, recommendations, toolOutputs, trace, ask, context);
    }

    public enum Status {
        OK,                 // 추천 완료
        NEED_CLARIFICATION, // 지역·거리 등 되묻기
        WEATHER_WARNING,    // 기상특보 → 추천 중지
        LIMIT_REACHED,      // 도구 호출 한도 도달 → 그때까지 결과로 답
        ERROR
    }

    public enum Ask { REGION, COURSE }

    public record Recommendation(String courseId, String reason) {}

    public static AgentResult weatherWarning(Map<String, Object> toolOutputs, List<String> trace) {
        return new AgentResult(Status.WEATHER_WARNING,
                "오늘은 기상특보가 있어 러닝을 쉬어 가는 걸 권해요.",
                List.of(), List.of(), toolOutputs, trace);
    }
}
