package com.rpm.jejurun.agent.llm;

import com.rpm.jejurun.agent.service.AgentService.ChatMessage;
import com.rpm.jejurun.agent.tools.AgentTool;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import com.rpm.jejurun.external.ExternalHttp;
import java.util.*;
import java.util.function.BiFunction;

/**
 * Google Gemini API (generateContent + function calling). GEMINI_API_KEY (Google AI Studio에서 발급).
 * 모델이 돌려준 content(생각 서명 thoughtSignature 포함)는 손대지 않고 그대로 대화에 다시 붙입니다.
 */
public class GeminiChatModel implements ChatModel {

    static final String BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models/";
    /** 거절로 보는 종료 이유 */
    private static final Set<String> BLOCKED = Set.of("SAFETY", "PROHIBITED_CONTENT", "BLOCKLIST", "SPII", "IMAGE_SAFETY");

    private final String model;
    private final int maxOutputTokens;
    /** (요청 URI, 요청 본문 JSON) → 응답 본문 JSON. 테스트에서 바꿔 끼움 */
    private final BiFunction<URI, String, String> http;
    private final JsonMapper mapper = JsonMapper.builder().build();

    /** 샘플링 온도. null이면 보내지 않음(모델 기본값). Gemini 2.5에서 한글 글자가 깨질 때 낮춤 (#25) */
    private final Double temperature;

    /** 생각 수준 (minimal, low, medium, high). null이면 보내지 않음(모델 기본값). 응답 시간 줄이기 (#25) */
    private final String thinkingLevel;

    public GeminiChatModel(String apiKey, String model, int maxOutputTokens, Double temperature, String thinkingLevel) {
        this(model, maxOutputTokens, temperature, thinkingLevel, defaultHttp(apiKey));
    }

    GeminiChatModel(String model, int maxOutputTokens, BiFunction<URI, String, String> http) {
        this(model, maxOutputTokens, null, null, http);
    }

    GeminiChatModel(String model, int maxOutputTokens, Double temperature, String thinkingLevel,
                    BiFunction<URI, String, String> http) {
        this.model = model;
        this.maxOutputTokens = maxOutputTokens;
        this.temperature = temperature;
        this.thinkingLevel = thinkingLevel;
        this.http = http;
    }

    @Override public String name() { return "gemini/" + model; }

    @Override
    public Conversation start(String systemPrompt, List<AgentTool> tools, List<ChatMessage> history) {
        ObjectNode request = mapper.createObjectNode();
        request.putObject("systemInstruction").putArray("parts").addObject().put("text", systemPrompt);
        // 도구 없이 글만 쓸 때(#26 소개글)는 빈 functionDeclarations를 보내지 않음
        ArrayNode declarations = tools.isEmpty() ? mapper.createArrayNode()
                : request.putArray("tools").addObject().putArray("functionDeclarations");
        for (AgentTool t : tools) {
            ObjectNode d = declarations.addObject();
            d.put("name", t.name());
            d.put("description", t.description());
            ObjectNode params = d.putObject("parameters");
            params.put("type", "object");
            params.set("properties", mapper.valueToTree(t.properties()));
            if (!t.required().isEmpty()) params.set("required", mapper.valueToTree(t.required()));
        }
        ObjectNode generation = request.putObject("generationConfig").put("maxOutputTokens", maxOutputTokens);
        if (temperature != null) generation.put("temperature", temperature);
        if (thinkingLevel != null) generation.putObject("thinkingConfig").put("thinkingLevel", thinkingLevel);
        ArrayNode contents = request.putArray("contents");
        for (ChatMessage m : history) {
            ObjectNode c = contents.addObject();
            c.put("role", "assistant".equals(m.role()) ? "model" : "user");
            c.putArray("parts").addObject().put("text", m.content());
        }
        URI uri = URI.create(BASE_URL + model + ":generateContent");

        return new Conversation() {
            @Override
            public Reply next() {
                JsonNode response = mapper.readTree(http.apply(uri, mapper.writeValueAsString(request)));
                JsonNode candidate = response.path("candidates").path(0);
                if (candidate.isMissingNode()) {
                    // 프롬프트 자체가 차단되면 candidates 없이 promptFeedback.blockReason만 옴
                    return Reply.refusal();
                }
                if (BLOCKED.contains(candidate.path("finishReason").asString(""))) {
                    return Reply.refusal();
                }
                JsonNode content = candidate.path("content");
                if (content.isObject()) {
                    ObjectNode copy = (ObjectNode) content.deepCopy();
                    copy.put("role", "model");
                    contents.add(copy);
                }
                StringBuilder text = new StringBuilder();
                List<ToolCall> calls = new ArrayList<>();
                int seq = 0;
                for (JsonNode part : content.path("parts")) {
                    if (part.has("functionCall")) {
                        JsonNode fc = part.get("functionCall");
                        @SuppressWarnings("unchecked")
                        Map<String, Object> args = fc.has("args")
                                ? mapper.treeToValue(fc.get("args"), Map.class) : Map.of();
                        String id = fc.path("id").asString("call-" + (seq++));
                        calls.add(new ToolCall(id, fc.path("name").asString(), args));
                    } else if (part.has("text") && !part.path("thought").asBoolean(false)) {
                        text.append(part.get("text").asString());
                    }
                }
                return new Reply(text.toString(), calls, false);
            }

            @Override
            public void addToolResults(List<ToolResult> results) {
                ObjectNode turn = contents.addObject();
                turn.put("role", "user");
                ArrayNode parts = turn.putArray("parts");
                for (ToolResult r : results) {
                    ObjectNode fr = parts.addObject().putObject("functionResponse");
                    if (!r.call().id().startsWith("call-")) fr.put("id", r.call().id());
                    fr.put("name", r.call().name());
                    // response는 객체여야 함: 성공은 {"result": 도구 결과}, 실패는 {"error": 메시지}
                    ObjectNode response = fr.putObject("response");
                    if (r.isError()) {
                        response.put("error", r.content());
                    } else {
                        response.set("result", parseOrText(r.content()));
                    }
                }
            }

            @Override
            public void addUserMessage(String text) {
                ObjectNode turn = contents.addObject();
                turn.put("role", "user");
                turn.putArray("parts").addObject().put("text", text);
            }
        };
    }

    private JsonNode parseOrText(String content) {
        try {
            return mapper.readTree(content);
        } catch (RuntimeException e) {
            return mapper.getNodeFactory().stringNode(content);
        }
    }

    /** 호출 한 번의 최대 대기 시간. 넘으면 AgentService가 "잠시 후 다시" 안내 */
    static final Duration CALL_TIMEOUT = Duration.ofSeconds(60);

    /** 429·5xx(일시 과부하)만 1회 재시도. 시간 초과는 기다린 시간이 두 배가 되므로 재시도하지 않음 */
    private static BiFunction<URI, String, String> defaultHttp(String apiKey) {
        HttpClient client = HttpClient.newBuilder().connectTimeout(ExternalHttp.CONNECT_TIMEOUT).build();
        return (uri, body) -> ExternalHttp.retry("Gemini", uri, 2, Duration.ofSeconds(2), false, () ->
                ExternalHttp.body(client.send(HttpRequest.newBuilder(uri)
                                .timeout(CALL_TIMEOUT)
                                .header("Content-Type", "application/json")
                                .header("x-goog-api-key", apiKey)   // 키는 URL이 아니라 헤더로 (로그에 안 남게)
                                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                                .build(),
                        HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))));
    }
}
