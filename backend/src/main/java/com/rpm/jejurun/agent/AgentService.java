package com.rpm.jejurun.agent;

import com.anthropic.client.AnthropicClient;
import com.anthropic.models.messages.*;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;
import com.rpm.jejurun.config.AppProperties;
import com.rpm.jejurun.course.CourseRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * 에이전트 루프 (Claude API tool use, 수동 루프).
 *
 * 안전장치 (기획서 "에이전트 안전장치"):
 *  - 기상특보: get_weather 결과에 warning=true면 서버가 즉시 루프를 멈춤 (AI 판단에 맡기지 않음)
 *  - 도구 호출 최대 15번, 같은 도구를 같은 입력으로 다시 부르면 중단
 *  - 최종 코스 ID가 목록에 있는지 서버가 확인
 *  - 금지 표현 검사
 *  - 기어 드롭은 초안까지만 (신청은 사용자가 화면에서 버튼으로)
 */
@Service
public class AgentService {

    private static final Logger log = LoggerFactory.getLogger(AgentService.class);

    public record ChatMessage(String role, String content) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record FinalAnswer(String status, String reply, List<String> assumptions,
                       List<AgentResult.Recommendation> recommendations) {}

    private final AnthropicClient client;
    private final ToolRegistry tools;
    private final CourseRepository courses;
    private final SafetyGuard safety;
    private final AppProperties props;
    private final JsonMapper mapper = JsonMapper.builder()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();
    private final String systemPrompt;

    public AgentService(AnthropicClient client, ToolRegistry tools, CourseRepository courses,
                        SafetyGuard safety, AppProperties props) throws IOException {
        this.client = client;
        this.tools = tools;
        this.courses = courses;
        this.safety = safety;
        this.props = props;
        this.systemPrompt = new ClassPathResource("prompts/system-prompt.md")
                .getContentAsString(StandardCharsets.UTF_8);
    }

    public AgentResult run(List<ChatMessage> history) {
        MessageCreateParams.Builder params = MessageCreateParams.builder()
                .model(props.agent().model())
                .maxTokens(props.agent().maxTokens())
                .system(systemPrompt)
                .outputConfig(OutputConfig.builder().effort(OutputConfig.Effort.MEDIUM).build());
        tools.definitions().forEach(params::addTool);

        for (ChatMessage m : history) {
            if ("assistant".equals(m.role())) params.addAssistantMessage(m.content());
            else params.addUserMessage(m.content());
        }

        Map<String, Object> toolOutputs = new LinkedHashMap<>();
        List<String> trace = new ArrayList<>();
        Set<String> seenCalls = new HashSet<>();
        int toolCalls = 0;

        while (true) {
            Message response = client.messages().create(params.build());
            params.addMessage(response);

            StopReason stop = response.stopReason().orElse(null);
            if (StopReason.REFUSAL.equals(stop)) {
                return error("요청을 처리할 수 없어요. 러닝 코스 조건으로 다시 말씀해 주세요.", toolOutputs, trace);
            }
            if (!StopReason.TOOL_USE.equals(stop)) {
                return finish(textOf(response), toolOutputs, trace, AgentResult.Status.OK);
            }

            List<ContentBlockParam> results = new ArrayList<>();
            for (ContentBlock block : response.content()) {
                Optional<ToolUseBlock> maybeUse = block.toolUse();
                if (maybeUse.isEmpty()) continue;
                ToolUseBlock use = maybeUse.get();

                toolCalls++;
                @SuppressWarnings("unchecked")
                Map<String, Object> input = (Map<String, Object>) use._input().convert(Map.class);
                String callKey = use.name() + ":" + input;
                trace.add(use.name());

                if (toolCalls > props.agent().maxToolCalls() || !seenCalls.add(callKey)) {
                    log.warn("도구 호출 중단: count={}, call={}", toolCalls, callKey);
                    return finishWithPartial(toolOutputs, trace);
                }

                String content;
                boolean isError = false;
                try {
                    Object output = tools.execute(use.name(), input);
                    toolOutputs.put(use.name(), output);
                    if ("get_weather".equals(use.name()) && hasWarning(output)) {
                        return AgentResult.weatherWarning(toolOutputs, trace);
                    }
                    content = mapper.writeValueAsString(output);
                } catch (Exception e) {
                    isError = true;
                    content = "도구 실행 실패: " + e.getMessage();
                }
                results.add(ContentBlockParam.ofToolResult(ToolResultBlockParam.builder()
                        .toolUseId(use.id())
                        .content(content)
                        .isError(isError)
                        .build()));
            }
            // 병렬 호출 결과는 한 user 메시지에 모아서 돌려줍니다.
            params.addMessage(MessageParam.ofUserOfContentBlockParams(results));
        }
    }

    private AgentResult finish(String text, Map<String, Object> toolOutputs, List<String> trace,
                               AgentResult.Status defaultStatus) {
        FinalAnswer answer = parseFinalAnswer(text);
        if (answer == null) {
            return new AgentResult(defaultStatus, safety.sanitize(text), List.of(), List.of(), toolOutputs, trace);
        }
        List<AgentResult.Recommendation> valid = Optional.ofNullable(answer.recommendations()).orElse(List.of())
                .stream()
                .filter(r -> courses.exists(r.courseId()))            // 38개 목록 밖 코스는 버림
                .limit(3)
                .map(r -> new AgentResult.Recommendation(r.courseId(), safety.sanitize(r.reason())))
                .toList();
        AgentResult.Status status = "NEED_CLARIFICATION".equals(answer.status())
                ? AgentResult.Status.NEED_CLARIFICATION : defaultStatus;
        return new AgentResult(status, safety.sanitize(answer.reply()),
                Optional.ofNullable(answer.assumptions()).orElse(List.of()), valid, toolOutputs, trace);
    }

    /** 호출 한도에 걸리면 지금까지의 도구 결과만으로 답합니다. TODO: score_courses 결과로 상위 코스 채우기 */
    private AgentResult finishWithPartial(Map<String, Object> toolOutputs, List<String> trace) {
        return new AgentResult(AgentResult.Status.LIMIT_REACHED,
                "확인한 정보까지로 코스를 골라 봤어요.", List.of(), List.of(), toolOutputs, trace);
    }

    private AgentResult error(String reply, Map<String, Object> toolOutputs, List<String> trace) {
        return new AgentResult(AgentResult.Status.ERROR, reply, List.of(), List.of(), toolOutputs, trace);
    }

    private String textOf(Message response) {
        StringBuilder sb = new StringBuilder();
        for (ContentBlock block : response.content()) {
            block.text().ifPresent(t -> sb.append(t.text()));
        }
        return sb.toString();
    }

    /** 최종 답은 시스템 프롬프트에서 정한 JSON 형식. 앞뒤 텍스트가 섞여도 첫 { ~ 마지막 } 만 읽습니다. */
    private FinalAnswer parseFinalAnswer(String text) {
        int s = text.indexOf('{');
        int e = text.lastIndexOf('}');
        if (s < 0 || e <= s) return null;
        try {
            return mapper.readValue(text.substring(s, e + 1), FinalAnswer.class);
        } catch (JacksonException ex) {
            log.warn("최종 답 JSON 파싱 실패", ex);
            return null;
        }
    }

    private boolean hasWarning(Object output) {
        return output instanceof Map<?, ?> m && Boolean.TRUE.equals(m.get("warning"));
    }
}
