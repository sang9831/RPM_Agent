package com.rpm.jejurun.agent.llm;

import com.rpm.jejurun.agent.AgentService.ChatMessage;
import com.rpm.jejurun.agent.AgentTool;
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

    public GeminiChatModel(String apiKey, String model, int maxOutputTokens) {
        this(model, maxOutputTokens, defaultHttp(apiKey));
    }

    GeminiChatModel(String model, int maxOutputTokens, BiFunction<URI, String, String> http) {
        this.model = model;
        this.maxOutputTokens = maxOutputTokens;
        this.http = http;
    }

    @Override public String name() { return "gemini/" + model; }

    @Override
    public Conversation start(String systemPrompt, List<AgentTool> tools, List<ChatMessage> history) {
        ObjectNode request = mapper.createObjectNode();
        request.putObject("systemInstruction").putArray("parts").addObject().put("text", systemPrompt);
        ArrayNode declarations = request.putArray("tools").addObject().putArray("functionDeclarations");
        for (AgentTool t : tools) {
            ObjectNode d = declarations.addObject();
            d.put("name", t.name());
            d.put("description", t.description());
            ObjectNode params = d.putObject("parameters");
            params.put("type", "object");
            params.set("properties", mapper.valueToTree(t.properties()));
            if (!t.required().isEmpty()) params.set("required", mapper.valueToTree(t.required()));
        }
        request.putObject("generationConfig").put("maxOutputTokens", maxOutputTokens);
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
        };
    }

    private JsonNode parseOrText(String content) {
        try {
            return mapper.readTree(content);
        } catch (RuntimeException e) {
            return mapper.getNodeFactory().stringNode(content);
        }
    }

    private static BiFunction<URI, String, String> defaultHttp(String apiKey) {
        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
        return (uri, body) -> {
            try {
                HttpResponse<String> res = client.send(HttpRequest.newBuilder(uri)
                                .timeout(Duration.ofSeconds(120))
                                .header("Content-Type", "application/json")
                                .header("x-goog-api-key", apiKey)   // 키는 URL이 아니라 헤더로 (로그에 안 남게)
                                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                                .build(),
                        HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                if (res.statusCode() != 200) {
                    String b = res.body() == null ? "" : res.body().replaceAll("\\s+", " ");
                    throw new IllegalStateException("Gemini API HTTP " + res.statusCode() + " "
                            + b.substring(0, Math.min(300, b.length())));
                }
                return res.body();
            } catch (java.io.IOException e) {
                throw new IllegalStateException("Gemini API 연결 실패: " + e.getMessage(), e);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("중단됨", e);
            }
        };
    }
}
