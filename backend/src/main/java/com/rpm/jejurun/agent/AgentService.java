package com.rpm.jejurun.agent;

import com.rpm.jejurun.agent.llm.ChatModel;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;
import com.rpm.jejurun.config.AppProperties;
import com.rpm.jejurun.course.CourseRepository;
import com.rpm.jejurun.weather.WeatherService;
import com.rpm.jejurun.weather.WeatherWarningService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * 에이전트 루프 (tool use 수동 루프). 모델 호출은 ChatModel(Claude 또는 Gemini)이 맡습니다.
 *
 * 안전장치 (기획서 "에이전트 안전장치"):
 *  - 기상특보: get_weather 결과에 warning=true면 서버가 즉시 루프를 멈춤 (AI 판단에 맡기지 않음)
 *  - 도구 호출 최대 15번, 같은 도구를 같은 입력으로 다시 부르면 중단
 *  - 최종 코스 ID가 목록에 있는지 서버가 확인
 *  - 금지 표현 검사
 *  - 기어 드롭은 초안까지만 (신청은 사용자가 화면에서 버튼으로)
 *  - 외부 API 실패 (#14): AI 호출 실패는 500 대신 ERROR와 안내, 특보 확인 실패는 서버가 안내 문구를 붙임
 */
@Service
public class AgentService {

    private static final Logger log = LoggerFactory.getLogger(AgentService.class);

    public record ChatMessage(String role, String content) {}

    static final String MODEL_FAILED = "AI 응답이 늦어져 추천을 마치지 못했어요. 잠시 후 다시 시도해 주세요.";

    @JsonIgnoreProperties(ignoreUnknown = true)
    record FinalAnswer(String status, String reply, List<String> assumptions,
                       List<AgentResult.Recommendation> recommendations) {}

    private final ChatModel model;
    private final ToolRegistry tools;
    private final CourseRepository courses;
    private final SafetyGuard safety;
    private final AppProperties props;
    private final JsonMapper mapper = JsonMapper.builder()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();
    private final String systemPrompt;
    /** 모델은 오늘 날짜를 모르므로 요청마다 알려 줌 ("내일"을 2025년으로 넘기던 문제) */
    private Clock clock = Clock.system(WeatherService.KST);

    public AgentService(ChatModel model, ToolRegistry tools, CourseRepository courses,
                        SafetyGuard safety, AppProperties props) throws IOException {
        this.model = model;
        this.tools = tools;
        this.courses = courses;
        this.safety = safety;
        this.props = props;
        this.systemPrompt = new ClassPathResource("prompts/system-prompt.md")
                .getContentAsString(StandardCharsets.UTF_8);
    }

    public AgentResult run(List<ChatMessage> history) {
        ChatModel.Conversation conversation = model.start(systemPrompt + now(clock), tools.all(), history);

        Map<String, Object> toolOutputs = new LinkedHashMap<>();
        Map<String, Map<String, Object>> toolInputs = new LinkedHashMap<>();
        List<String> trace = new ArrayList<>();
        Set<String> seenCalls = new HashSet<>();
        int toolCalls = 0;

        while (true) {
            ChatModel.Reply reply;
            try {
                reply = conversation.next();
            } catch (RuntimeException e) {
                log.error("AI 모델 호출 실패 ({}): {}", model.name(), e.getMessage());
                return error(MODEL_FAILED, toolOutputs, trace);
            }
            if (reply.refused()) {
                return error("요청을 처리할 수 없어요. 러닝 코스 조건으로 다시 말씀해 주세요.", toolOutputs, trace);
            }
            if (reply.toolCalls().isEmpty()) {
                AgentResult done = finish(reply.text(), toolOutputs, trace, AgentResult.Status.OK);
                return done.withContext(ConversationContext.summarize(done.recommendations(), toolInputs, toolOutputs, courses));
            }

            List<ChatModel.ToolResult> results = new ArrayList<>();
            for (ChatModel.ToolCall call : reply.toolCalls()) {
                toolCalls++;
                String callKey = call.name() + ":" + call.input();
                trace.add(call.name());

                if (toolCalls > props.agent().maxToolCalls() || !seenCalls.add(callKey)) {
                    log.warn("도구 호출 중단: count={}, call={}", toolCalls, callKey);
                    return finishWithPartial(toolOutputs, trace);
                }

                String content;
                boolean isError = false;
                try {
                    Object output = tools.execute(call.name(), call.input());
                    toolOutputs.put(call.name(), output);
                    toolInputs.put(call.name(), call.input());
                    if ("get_weather".equals(call.name()) && hasWarning(output)) {
                        return AgentResult.weatherWarning(toolOutputs, trace);
                    }
                    content = mapper.writeValueAsString(output);
                } catch (Exception e) {
                    isError = true;
                    content = "도구 실행 실패: " + e.getMessage();
                }
                results.add(new ChatModel.ToolResult(call, content, isError));
            }
            // 병렬 호출 결과는 한 메시지에 모아서 돌려줍니다.
            conversation.addToolResults(results);
        }
    }

    private AgentResult finish(String text, Map<String, Object> toolOutputs, List<String> trace,
                               AgentResult.Status defaultStatus) {
        FinalAnswer answer = parseFinalAnswer(text);
        if (answer == null) {
            return new AgentResult(defaultStatus, safety.sanitize(text), withServerNotes(null, toolOutputs), List.of(), toolOutputs, trace);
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
                withServerNotes(answer.assumptions(), toolOutputs), valid, toolOutputs, trace);
    }

    /** 호출 한도에 걸리면 지금까지의 도구 결과만으로 답합니다. TODO: score_courses 결과로 상위 코스 채우기 */
    private AgentResult finishWithPartial(Map<String, Object> toolOutputs, List<String> trace) {
        return new AgentResult(AgentResult.Status.LIMIT_REACHED,
                "확인한 정보까지로 코스를 골라 봤어요.", List.of(), List.of(), toolOutputs, trace);
    }

    void setClock(Clock clock) {
        this.clock = clock;
    }

    private static final String[] DAYS = {"월", "화", "수", "목", "금", "토", "일"};

    /** 시스템 프롬프트 끝에 붙이는 현재 시각 (한국 시간). 바뀌는 값이라 고정된 프롬프트 뒤에 둠 */
    static String now(Clock clock) {
        LocalDateTime t = LocalDateTime.now(clock);
        LocalDate d = t.toLocalDate();
        return "\n\n## 지금\n"
                + "- 지금은 " + d + " (" + DAYS[d.getDayOfWeek().getValue() - 1] + ") "
                + t.toLocalTime().truncatedTo(ChronoUnit.MINUTES) + ", 한국 시간이야.\n"
                + "- 내일은 " + d.plusDays(1) + ", 모레는 " + d.plusDays(2) + "야. 도구에 넘기는 날짜·시각은 이 기준으로 YYYY-MM-DD, YYYY-MM-DDTHH:mm으로 써.\n";
    }

    /** 특보를 확인하지 못했으면 AI 답과 상관없이 안내를 붙입니다 (안전 쪽) */
    private static List<String> withServerNotes(List<String> assumptions, Map<String, Object> toolOutputs) {
        List<String> out = new ArrayList<>(Optional.ofNullable(assumptions).orElse(List.of()));
        if (toolOutputs.get("get_weather") instanceof Map<?, ?> w && Boolean.FALSE.equals(w.get("warningChecked"))
                && !out.contains(WeatherWarningService.CHECK_FAILED)) {
            out.add(WeatherWarningService.CHECK_FAILED);
        }
        return out;
    }

    private AgentResult error(String reply, Map<String, Object> toolOutputs, List<String> trace) {
        return new AgentResult(AgentResult.Status.ERROR, reply, List.of(), List.of(), toolOutputs, trace);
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
