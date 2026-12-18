package com.rpm.jejurun.agent.llm;

import com.rpm.jejurun.agent.service.AgentService.ChatMessage;
import com.rpm.jejurun.agent.tools.AgentTool;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** 실제 Gemini API 없이, 정해 둔 응답으로 요청·응답 변환을 검사합니다. */
class GeminiChatModelTest {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private final List<JsonNode> requests = new ArrayList<>();
    private final List<URI> uris = new ArrayList<>();
    private final Deque<String> script = new ArrayDeque<>();

    private GeminiChatModel model() {
        return new GeminiChatModel("gemini-test", 1000, (uri, body) -> {
            uris.add(uri);
            requests.add(MAPPER.readTree(body));
            return script.remove();
        });
    }

    private static final AgentTool SEARCH = new AgentTool() {
        @Override public String name() { return "search_courses"; }
        @Override public String description() { return "코스 검색"; }
        @Override public Map<String, Object> properties() {
            return Map.of("region", AgentTool.prop("string", "지역"));
        }
        @Override public List<String> required() { return List.of("region"); }
        @Override public Object execute(Map<String, Object> input) { return Map.of(); }
    };

    @Test
    void 도구가_없으면_tools를_보내지_않고_덧붙인_사용자_메시지는_user_턴이다() {   // #26 소개글, #23 다시 요청
        script.add("""
                {"candidates":[{"content":{"role":"model","parts":[{"text":"첫 답"}]},"finishReason":"STOP"}]}""");
        script.add("""
                {"candidates":[{"content":{"role":"model","parts":[{"text":"고친 답"}]},"finishReason":"STOP"}]}""");
        ChatModel.Conversation c = model().start("s", List.of(), List.of(new ChatMessage("user", "q")));
        c.next();
        c.addUserMessage("다시 써");
        assertThat(c.next().text()).isEqualTo("고친 답");

        assertThat(requests.getFirst().has("tools")).isFalse();
        JsonNode contents = requests.get(1).get("contents");
        JsonNode last = contents.get(contents.size() - 1);
        assertThat(last.get("role").asString()).isEqualTo("user");
        assertThat(last.get("parts").get(0).get("text").asString()).isEqualTo("다시 써");
    }

    @Test
    void 도구_호출과_결과를_Gemini_형식으로_주고받는다() {
        script.add("""
                {"candidates":[{"content":{"role":"model","parts":[
                  {"functionCall":{"name":"search_courses","args":{"region":"JEJU_WEST"}},"thoughtSignature":"sig-1"}
                ]},"finishReason":"STOP"}]}""");
        script.add("""
                {"candidates":[{"content":{"role":"model","parts":[
                  {"text":"생각 중","thought":true},{"text":"{\\"status\\":\\"OK\\"}"}
                ]},"finishReason":"STOP"}]}""");

        ChatModel.Conversation c = model().start("시스템", List.of(SEARCH),
                List.of(new ChatMessage("user", "안녕"), new ChatMessage("assistant", "어디서요?"), new ChatMessage("user", "한림")));

        ChatModel.Reply first = c.next();
        assertThat(first.refused()).isFalse();
        assertThat(first.toolCalls()).singleElement().satisfies(call -> {
            assertThat(call.name()).isEqualTo("search_courses");
            assertThat(call.input()).containsEntry("region", "JEJU_WEST");
        });

        c.addToolResults(List.of(new ChatModel.ToolResult(first.toolCalls().getFirst(), "{\"count\":2}", false)));
        ChatModel.Reply second = c.next();
        assertThat(second.toolCalls()).isEmpty();
        assertThat(second.text()).isEqualTo("{\"status\":\"OK\"}");   // thought 텍스트는 뺌

        assertThat(uris.getFirst().toString()).endsWith("/models/gemini-test:generateContent").doesNotContain("key=");

        JsonNode req1 = requests.get(0);
        assertThat(req1.at("/systemInstruction/parts/0/text").asString()).isEqualTo("시스템");
        JsonNode decl = req1.at("/tools/0/functionDeclarations/0");
        assertThat(decl.path("name").asString()).isEqualTo("search_courses");
        assertThat(decl.at("/parameters/type").asString()).isEqualTo("object");
        assertThat(decl.at("/parameters/properties/region/type").asString()).isEqualTo("string");
        assertThat(decl.at("/parameters/required/0").asString()).isEqualTo("region");
        assertThat(req1.path("contents")).hasSize(3);
        assertThat(req1.at("/contents/1/role").asString()).isEqualTo("model");

        // 두 번째 요청: 모델의 함수 호출(서명 포함 그대로) + 함수 결과
        JsonNode contents = requests.get(1).path("contents");
        assertThat(contents).hasSize(5);
        assertThat(contents.at("/3/role").asString()).isEqualTo("model");
        assertThat(contents.at("/3/parts/0/thoughtSignature").asString()).isEqualTo("sig-1");
        assertThat(contents.at("/4/role").asString()).isEqualTo("user");
        assertThat(contents.at("/4/parts/0/functionResponse/name").asString()).isEqualTo("search_courses");
        assertThat(contents.at("/4/parts/0/functionResponse/response/result/count").asInt()).isEqualTo(2);
    }

    @Test
    void 도구_실패는_error로_돌려준다() {
        script.add("""
                {"candidates":[{"content":{"role":"model","parts":[{"functionCall":{"id":"abc","name":"search_courses","args":{}}}]}}]}""");
        script.add("""
                {"candidates":[{"content":{"role":"model","parts":[{"text":"끝"}]}}]}""");
        ChatModel.Conversation c = model().start("s", List.of(SEARCH), List.of(new ChatMessage("user", "q")));
        ChatModel.ToolCall call = c.next().toolCalls().getFirst();
        assertThat(call.id()).isEqualTo("abc");
        c.addToolResults(List.of(new ChatModel.ToolResult(call, "도구 실행 실패: x", true)));
        c.next();
        JsonNode fr = requests.get(1).at("/contents/2/parts/0/functionResponse");
        assertThat(fr.path("id").asString()).isEqualTo("abc");
        assertThat(fr.at("/response/error").asString()).isEqualTo("도구 실행 실패: x");
    }

    @Test
    void 차단되면_거절로_본다() {
        script.add("{\"promptFeedback\":{\"blockReason\":\"SAFETY\"}}");
        script.add("{\"candidates\":[{\"finishReason\":\"SAFETY\"}]}");
        GeminiChatModel m = model();
        assertThat(m.start("s", List.of(), List.of(new ChatMessage("user", "q"))).next().refused()).isTrue();
        assertThat(m.start("s", List.of(), List.of(new ChatMessage("user", "q"))).next().refused()).isTrue();
    }
}
