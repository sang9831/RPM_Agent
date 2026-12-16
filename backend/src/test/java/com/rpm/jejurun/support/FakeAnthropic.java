package com.rpm.jejurun.support;

import com.anthropic.client.AnthropicClient;
import com.anthropic.core.ObjectMappers;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.services.blocking.MessageService;

import java.util.*;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Claude API를 부르지 않는 가짜 AnthropicClient. 응답을 순서대로 정해 두면 messages().create()가 하나씩 돌려줍니다.
 *
 * <pre>
 * FakeAnthropic fake = new FakeAnthropic()
 *         .toolUse("search_courses", Map.of("region", "JEJU_WEST"))
 *         .text("{\"status\":\"OK\", ...}");
 * AgentService agent = new AgentService(fake.client(), ...);
 * </pre>
 *
 * 스프링 테스트에서는 {@code @MockitoBean AnthropicClient}를 {@link #FakeAnthropic(AnthropicClient)}에 넘깁니다.
 */
public class FakeAnthropic {

    private static final com.fasterxml.jackson.databind.json.JsonMapper MAPPER = ObjectMappers.jsonMapper();

    private final AnthropicClient client;
    private final Deque<Object> script = new ArrayDeque<>();
    private final List<MessageCreateParams> requests = new ArrayList<>();
    private int toolUseSeq = 0;

    public FakeAnthropic() {
        this(mock(AnthropicClient.class));
    }

    /** 이미 만들어진 Mockito 목(예: @MockitoBean)에 응답 스크립트를 연결합니다. */
    public FakeAnthropic(AnthropicClient mockClient) {
        this.client = mockClient;
        MessageService messages = mock(MessageService.class);
        when(client.messages()).thenReturn(messages);
        when(messages.create(any(MessageCreateParams.class))).thenAnswer(inv -> {
            requests.add(inv.getArgument(0));
            Object next = script.poll();
            if (next == null) {
                throw new AssertionError("FakeAnthropic: 준비한 응답보다 API 호출이 많아요 (" + requests.size() + "번째)");
            }
            if (next instanceof RuntimeException e) throw e;
            return (Message) next;
        });
    }

    public AnthropicClient client() {
        return client;
    }

    /** 텍스트로 끝나는 응답 (stop_reason = end_turn) */
    public FakeAnthropic text(String text) {
        return add("end_turn", List.of(textBlock(text)));
    }

    /** 도구 하나를 부르는 응답 (stop_reason = tool_use) */
    public FakeAnthropic toolUse(String name, Map<String, ?> input) {
        return add("tool_use", List.of(toolUseBlock(name, input)));
    }

    /** 여러 도구를 한 번에 부르는 응답 (병렬 호출). 각 항목은 Map.entry(도구 이름, 입력) */
    @SafeVarargs
    public final FakeAnthropic toolUses(Map.Entry<String, ? extends Map<String, ?>>... calls) {
        List<Map<String, Object>> blocks = new ArrayList<>();
        for (var call : calls) blocks.add(toolUseBlock(call.getKey(), call.getValue()));
        return add("tool_use", blocks);
    }

    /** 거절 응답 (stop_reason = refusal) */
    public FakeAnthropic refusal() {
        return add("refusal", List.of());
    }

    /** API 호출이 실패함 (시간 초과 등) */
    public FakeAnthropic failure(RuntimeException e) {
        script.add(e);
        return this;
    }

    /** 지금까지 받은 요청 (순서대로) */
    public List<MessageCreateParams> requests() {
        return List.copyOf(requests);
    }

    /** 아직 쓰지 않은 응답 수 */
    public int remaining() {
        return script.size();
    }

    /**
     * 실제 API 응답과 같은 JSON을 만들어 SDK로 읽습니다.
     * SDK 빌더는 버전마다 필수 필드가 늘어나서, JSON으로 만드는 편이 SDK를 올려도 덜 깨집니다.
     */
    private FakeAnthropic add(String stopReason, List<Map<String, Object>> content) {
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("id", "msg_fake_" + (requests.size() + script.size() + 1));
        json.put("type", "message");
        json.put("role", "assistant");
        json.put("model", "test-model");
        json.put("content", content);
        json.put("stop_reason", stopReason);
        json.put("stop_sequence", null);
        json.put("usage", Map.of("input_tokens", 0, "output_tokens", 0));
        try {
            script.add(MAPPER.readValue(MAPPER.writeValueAsString(json), Message.class));
        } catch (Exception e) {
            throw new IllegalStateException("가짜 응답 JSON을 Message로 읽지 못했어요: " + json, e);
        }
        return this;
    }

    private static Map<String, Object> textBlock(String text) {
        Map<String, Object> block = new LinkedHashMap<>();
        block.put("type", "text");
        block.put("text", text);
        block.put("citations", null);
        return block;
    }

    private Map<String, Object> toolUseBlock(String name, Map<String, ?> input) {
        Map<String, Object> block = new LinkedHashMap<>();
        block.put("type", "tool_use");
        block.put("id", "toolu_fake_" + (++toolUseSeq));
        block.put("name", name);
        block.put("input", input);
        return block;
    }
}
