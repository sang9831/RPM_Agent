package com.rpm.jejurun.agent.llm;

import com.rpm.jejurun.agent.service.AgentService.ChatMessage;
import com.rpm.jejurun.agent.tools.AgentTool;

import java.util.List;
import java.util.Map;

/**
 * 에이전트 루프가 쓰는 AI 모델. 회사별 API 형식(Claude, Gemini)은 구현체가 맡고,
 * AgentService는 "답 받기 → 도구 실행 → 결과 돌려주기"만 반복합니다.
 */
public interface ChatModel {

    /** 로그용 이름 (예: gemini/gemini-3.5-flash) */
    String name();

    /** 시스템 프롬프트, 도구 목록, 지금까지의 대화로 새 대화를 시작합니다. */
    Conversation start(String systemPrompt, List<AgentTool> tools, List<ChatMessage> history);

    interface Conversation {
        /** 모델에게 다음 답을 받습니다. 받은 답은 대화에 자동으로 이어 붙습니다. */
        Reply next();

        /** 이번 답의 도구 호출 결과를 한 번에 대화에 붙입니다 (병렬 호출 결과는 한 메시지로). */
        void addToolResults(List<ToolResult> results);

        /** 사용자 입장의 메시지를 덧붙입니다. 금지 표현이 걸렸을 때 다시 써 달라고 요청하는 데 씁니다 (#23). */
        void addUserMessage(String text);
    }

    record ToolCall(String id, String name, Map<String, Object> input) {}

    record ToolResult(ToolCall call, String content, boolean isError) {}

    /**
     * @param text      답 텍스트 (도구 호출이 없으면 최종 답)
     * @param toolCalls 모델이 부른 도구들. 비어 있으면 대화 끝
     * @param refused   안전 정책으로 답을 거절함
     */
    record Reply(String text, List<ToolCall> toolCalls, boolean refused) {
        public static Reply refusal() {
            return new Reply("", List.of(), true);
        }
    }
}
