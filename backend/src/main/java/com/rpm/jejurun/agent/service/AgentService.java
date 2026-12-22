package com.rpm.jejurun.agent.service;

import com.rpm.jejurun.agent.dto.ConversationContext;
import com.rpm.jejurun.agent.dto.AgentResult;
import com.rpm.jejurun.agent.tools.ToolRegistry;
import com.rpm.jejurun.agent.llm.ChatModel;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;
import com.rpm.jejurun.config.properties.AppProperties;
import com.rpm.jejurun.course.repository.CourseRepository;
import com.rpm.jejurun.weather.service.WeatherService;
import com.rpm.jejurun.weather.service.WeatherWarningService;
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
import java.util.function.Consumer;

/**
 * 에이전트 루프 (tool use 수동 루프). 모델 호출은 ChatModel(Claude 또는 Gemini)이 맡습니다.
 *
 * 안전장치 (기획서 "에이전트 안전장치"):
 *  - 기상특보: get_weather 결과에 warning=true면 서버가 즉시 루프를 멈춤 (AI 판단에 맡기지 않음). 24시간 뒤부터 출발이면 경고만 (WeatherWarningService)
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

    private static final java.util.regex.Pattern BROKEN_UNICODE_ESCAPE =
            java.util.regex.Pattern.compile("\\\\u(?![0-9a-fA-F]{4})[0-9a-fA-F]{0,3}");

    /** 기어 드롭 신청을 취소했다는 말 (서버에는 취소 기능이 없음). "초안을 취소" 같은 말은 걸리지 않게 "신청"에만 */
    private static final java.util.regex.Pattern CANCEL_CLAIM =
            java.util.regex.Pattern.compile("신청\\S*\\s*취소(했|되었|됐|완료|해\\s?드렸)");
    static final String CANNOT_CANCEL = "기어 드롭 신청은 제가 취소할 수 없어요. 러너패스 문의 연락처로 직접 취소해 주세요.";

    /** "차 안 다니는 숲길", "차도 옆은 싫어요", "차 없지?"처럼 차 없는 길을 찾거나 묻는 말 */
    private static final java.util.regex.Pattern ASKS_NO_CAR =
            java.util.regex.Pattern.compile("(?<![주기])(차|차량|차도|자동차)(가|는|도|이|은)?(\\s.{0,8}?)?(없[는나지을]|안\\s?다[니녀]|안\\s?지나|다니지\\s?않|싫|피[하해]|적[은게])");
    static final String CAR_NOTE = "차도 표시는 큰 도로 기준이라, 표시가 없는 곳에도 차가 다닐 수 있어요.";

    static final String MODEL_FAILED = "AI 응답이 늦어져 추천을 마치지 못했어요. 잠시 후 다시 시도해 주세요.";

    /** 메모나 계획만 보내고 최종 답을 쓰지 않았을 때 다시 요청하는 횟수 */
    private static final int MAX_ASK_AGAIN = 2;

    @JsonIgnoreProperties(ignoreUnknown = true)
    record FinalAnswer(String status, String ask, String reply, List<String> assumptions,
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
        return run(history, tool -> {});
    }

    /** onTool: 도구를 실행하기 직전에 도구 이름을 알려 줌. 화면 진행 상황 표시용 (#24) */
    public AgentResult run(List<ChatMessage> history, Consumer<String> onTool) {
        AgentResult r = loop(history, onTool);
        // 차 없는 길을 물으면 AI가 빠뜨려도 서버가 안내를 붙임
        if (r.status() == AgentResult.Status.ERROR || r.status() == AgentResult.Status.WEATHER_WARNING
                || !ASKS_NO_CAR.matcher(history.getLast().content()).find()) return r;
        List<String> notes = new ArrayList<>(r.assumptions());
        notes.add(CAR_NOTE);
        return new AgentResult(r.status(), r.reply(), notes, r.recommendations(), r.toolOutputs(), r.trace(), r.ask(), r.context());
    }

    private AgentResult loop(List<ChatMessage> history, Consumer<String> onTool) {
        ChatModel.Conversation conversation = model.start(systemPrompt + now(clock), tools.all(), history);

        Map<String, Object> toolOutputs = new LinkedHashMap<>();
        Map<String, Map<String, Object>> toolInputs = new LinkedHashMap<>();
        List<String> trace = new ArrayList<>();
        Set<String> seenCalls = new HashSet<>();
        int toolCalls = 0;
        int askedAgain = 0;

        while (true) {
            ChatModel.Reply reply;
            long started = System.nanoTime();
            try {
                reply = conversation.next();
                // 응답 시간 측정용 (#25): 모델 한 번 부르는 데 걸린 시간과 그 답의 도구 호출
                log.info("모델 응답 {}ms → 도구 {}", (System.nanoTime() - started) / 1_000_000,
                        reply.toolCalls().stream().map(ChatModel.ToolCall::name).toList());
            } catch (RuntimeException e) {
                log.error("AI 모델 호출 실패 ({}): {}", model.name(), e.getMessage());
                return askedAgain > 0 ? partialOrError(toolOutputs, trace) : error(MODEL_FAILED, toolOutputs, trace);
            }
            if (reply.refused()) {
                return error("요청을 처리할 수 없어요. 러닝 코스 조건으로 다시 말씀해 주세요.", toolOutputs, trace);
            }
            if (reply.toolCalls().isEmpty()) {
                // "search_courses로 검색하겠습니다"처럼 계획이나 메모만 쓰고 끝낸 답은 내보내지 않고 다시 요청
                if (notFinalAnswer(reply.text(), askedAgain > 0)) {
                    log.warn("최종 답이 아님 (다시 요청한 횟수: {}): {}", askedAgain, reply.text());
                    if (askedAgain++ == MAX_ASK_AGAIN) return partialOrError(toolOutputs, trace);
                    conversation.addUserMessage("방금 답은 사용자에게 보여 줄 수 없어. 판단 과정이나 메모, 내부 도구 이름을 글로 쓰지 마. "
                            + "도구가 더 필요하면 지금 부르고, 아니면 다른 말 없이 {로 시작하는 최종 답 JSON 하나만 써. "
                            + "reply에는 사용자가 물은 것에 대한 답을 써.");
                    continue;
                }
                String finalText = rewriteIfUnsafe(conversation, reply.text());
                AgentResult done = finish(finalText, toolOutputs, trace, AgentResult.Status.OK);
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
                    onTool.accept(call.name());
                    long toolStarted = System.nanoTime();
                    Object output = tools.execute(call.name(), call.input());
                    log.info("도구 {} {}ms", call.name(), (System.nanoTime() - toolStarted) / 1_000_000);
                    if ("get_weather".equals(call.name())) output = keepNotice(toolOutputs.get("get_weather"), output);
                    toolOutputs.put(call.name(), "cut_route".equals(call.name())
                            ? mergeSegments(toolOutputs.get("cut_route"), output) : output);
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

    /** 화면에 나갈 내용에 도구 이름이 있는 답. 이미 다시 요청했으면 JSON이 아닌 글도 메모로 봄 */
    private boolean notFinalAnswer(String text, boolean askedAgain) {
        FinalAnswer answer = parseFinalAnswer(text);
        if (answer == null && askedAgain) return true;
        // JSON 앞에 붙은 메모는 화면에 나가지 않으므로 JSON 안만 봄
        String shown = answer == null ? text : mapper.writeValueAsString(answer);
        return tools.all().stream().anyMatch(t -> shown.contains(t.name()));
    }

    /** 다시 요청해도 쓸 답을 못 받았을 때: 도구 결과로 추천을 채울 수 있으면 채우고, 없으면 오류 안내 */
    private AgentResult partialOrError(Map<String, Object> toolOutputs, List<String> trace) {
        return partialRecommendations(toolOutputs).isEmpty()
                ? error(MODEL_FAILED, toolOutputs, trace) : finishWithPartial(toolOutputs, trace);
    }

    /**
     * 최종 답에 금지 표현이나 추천 이유의 숫자가 있으면 걸린 표현과 대신 쓸 표현을 알려 주고 한 번만 다시 받습니다 (#23).
     * 다시 받은 답도 걸리거나 요청이 실패하면 처음 답을 그대로 돌려주고, finish가 대체 문구로 바꿉니다.
     */
    private String rewriteIfUnsafe(ChatModel.Conversation conversation, String text) {
        List<String> problems = safetyProblems(text);
        if (problems.isEmpty()) return text;
        log.warn("안전 표현 검사에 걸림, 다시 요청: {}", problems);
        try {
            conversation.addUserMessage("방금 답에 쓰면 안 되는 표현이 있어: " + String.join(", ", problems)
                    + ". 이 표현 없이 같은 JSON 형식으로 다시 답해. " + SafetyGuard.REWRITE_HINT
                    + " reason에는 숫자(km, m/s, ℃, 분, %)를 쓰지 마.");
            ChatModel.Reply again = conversation.next();
            if (again.refused() || !again.toolCalls().isEmpty() || again.text().isBlank()) return text;
            List<String> remaining = safetyProblems(again.text());
            if (!remaining.isEmpty()) log.warn("다시 받은 답도 걸림, 대체 문구 사용: {}", remaining);
            return remaining.isEmpty() ? again.text() : text;
        } catch (RuntimeException e) {
            log.warn("안전 표현 다시 요청 실패, 대체 문구 사용: {}", e.getMessage());
            return text;
        }
    }

    /** 걸린 금지 표현과 숫자가 든 추천 이유. 없으면 빈 목록 */
    private List<String> safetyProblems(String text) {
        List<String> found = new ArrayList<>();
        FinalAnswer answer = parseFinalAnswer(text);
        if (answer == null) {
            if (!text.strip().startsWith("{")) found.addAll(safety.forbiddenFound(text));
            return found;
        }
        found.addAll(safety.forbiddenFound(answer.reply()));
        for (AgentResult.Recommendation r : Optional.ofNullable(answer.recommendations()).orElse(List.of())) {
            found.addAll(safety.forbiddenFound(r.reason()));
            if (safety.hasNumber(r.reason())) found.add("추천 이유의 숫자(" + r.reason() + ")");
        }
        return found.stream().distinct().toList();
    }

    /** cut_route를 여러 번 부르면 코스별 구간 정보(segments)를 합칩니다. 같은 코스는 나중 결과가 이김 (#21) */
    private static Object mergeSegments(Object previous, Object latest) {
        if (!(previous instanceof Map<?, ?> prev && prev.get("segments") instanceof Map<?, ?> prevSegs)
                || !(latest instanceof Map<?, ?> cur && cur.get("segments") instanceof Map<?, ?> curSegs)) {
            return latest;
        }
        Map<Object, Object> merged = new LinkedHashMap<>(prevSegs);
        merged.putAll(curSegs);
        return Map.of("segments", merged);
    }

    private AgentResult finish(String text, Map<String, Object> toolOutputs, List<String> trace,
                               AgentResult.Status defaultStatus) {
        FinalAnswer answer = parseFinalAnswer(text);
        if (answer == null) {
            // JSON 모양인데 못 읽었으면 원문(JSON)을 화면에 보내지 않음 (#25: 모델이 유니코드 이스케이프를 깨뜨린 경우)
            String reply = text.contains("{") ? MODEL_FAILED : safety.sanitize(text);
            return new AgentResult(defaultStatus, reply, withServerNotes(null, List.of(), toolOutputs), List.of(), toolOutputs, trace);
        }
        List<AgentResult.Recommendation> valid = Optional.ofNullable(answer.recommendations()).orElse(List.of())
                .stream()
                .filter(r -> courses.exists(r.courseId()))            // 38개 목록 밖 코스는 버림
                .limit(3)
                .map(r -> new AgentResult.Recommendation(r.courseId(), safety.sanitizeReason(r.reason())))
                .toList();
        AgentResult.Status status = "NEED_CLARIFICATION".equals(answer.status())
                ? AgentResult.Status.NEED_CLARIFICATION : defaultStatus;
        AgentResult.Ask ask = status != AgentResult.Status.NEED_CLARIFICATION ? null
                : "REGION".equals(answer.ask()) ? AgentResult.Ask.REGION
                : "COURSE".equals(answer.ask()) ? AgentResult.Ask.COURSE : null;
        // 가벼운 모델(3.1 Flash-Lite)이 프롬프트 규칙을 어기고 "신청은 취소되었습니다"라고 답한 적이 있음 (#25)
        String reply = CANCEL_CLAIM.matcher(answer.reply()).find() ? CANNOT_CANCEL : safety.sanitize(answer.reply());
        return new AgentResult(status, reply,
                withServerNotes(answer.assumptions(), valid, toolOutputs), valid, toolOutputs, trace, ask, null);
    }

    /**
     * 호출 한도에 걸리거나 같은 호출을 반복해 멈추면 지금까지의 도구 결과만으로 답합니다 (#22).
     * 마지막 score_courses 상위 코스, 없으면 search_courses 결과 앞쪽으로 추천을 채웁니다. 이유는 AI 대신 점수 근거로 만듭니다.
     */
    private AgentResult finishWithPartial(Map<String, Object> toolOutputs, List<String> trace) {
        List<AgentResult.Recommendation> recs = partialRecommendations(toolOutputs);
        return new AgentResult(AgentResult.Status.LIMIT_REACHED, "확인한 정보까지로 코스를 골라 봤어요.",
                withServerNotes(null, recs, toolOutputs), recs, toolOutputs, trace);
    }

    private List<AgentResult.Recommendation> partialRecommendations(Map<String, Object> toolOutputs) {
        List<AgentResult.Recommendation> recs = new ArrayList<>();
        if (toolOutputs.get("score_courses") instanceof Map<?, ?> s && s.get("ranked") instanceof List<?> ranked) {
            for (Object o : ranked) {
                if (!(o instanceof Map<?, ?> row) || !(row.get("id") instanceof String id) || !courses.exists(id)) continue;
                recs.add(new AgentResult.Recommendation(id, scoreReason(row)));
            }
        } else if (toolOutputs.get("search_courses") instanceof Map<?, ?> s && s.get("courses") instanceof List<?> found) {
            for (Object o : found) {
                if (o instanceof Map<?, ?> row && row.get("id") instanceof String id && courses.exists(id)) {
                    recs.add(new AgentResult.Recommendation(id, "검색 조건에 맞는 코스예요."));
                }
            }
        }
        return recs.stream().limit(3).toList();
    }

    /** 점수를 올린 규칙 이름으로 만든 기본 추천 이유 */
    private static String scoreReason(Map<?, ?> row) {
        List<String> good = new ArrayList<>();
        if (row.get("factors") instanceof List<?> factors) {
            for (Object f : factors) {
                if (f instanceof Map<?, ?> m && m.get("points") instanceof Number p && p.intValue() > 0 && m.get("rule") instanceof String rule) {
                    good.add(rule);
                }
            }
        }
        return good.isEmpty() ? "조건에 맞는 코스예요." : "점수 근거: " + String.join(", ", good);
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

    static final String NO_FORECAST = "아직 날씨 예보가 없는 날짜라 날씨는 반영하지 못했어요.";

    /**
     * AI가 빠뜨려도 도구 결과로 확실한 안내는 서버가 붙입니다 (#14, #25).
     * 특보 확인 실패, 예보 없음, 코스가 원하는 거리보다 짧음, 예상 시간에 쓴 페이스 기준.
     */
    private List<String> withServerNotes(List<String> assumptions, List<AgentResult.Recommendation> recs,
                                         Map<String, Object> toolOutputs) {
        List<String> out = new ArrayList<>(Optional.ofNullable(assumptions).orElse(List.of()));
        if (toolOutputs.get("get_weather") instanceof Map<?, ?> w) {
            if (Boolean.FALSE.equals(w.get("warningChecked")) && !out.contains(WeatherWarningService.CHECK_FAILED)) {
                out.add(WeatherWarningService.CHECK_FAILED);
            }
            if (Boolean.FALSE.equals(w.get("forecastAvailable")) && out.stream().noneMatch(a -> a.contains("예보"))) {
                out.add(NO_FORECAST);
            }
        }
        Map<?, ?> segments = toolOutputs.get("cut_route") instanceof Map<?, ?> m && m.get("segments") instanceof Map<?, ?> sg ? sg : Map.of();
        Double pace = null;
        for (AgentResult.Recommendation r : recs) {
            if (!(segments.get(r.courseId()) instanceof Map<?, ?> seg)) continue;
            if (seg.get("shortBy") instanceof Number shortBy) {
                String name = courses.findById(r.courseId()).map(c -> c.name()).orElse(r.courseId());
                out.add(name + "는 코스 전체가 원하는 거리보다 " + shortBy + "km 짧아요. 코스를 이어 붙이는 기능은 없어요.");
            }
            if (pace == null && seg.get("paceMinPerKm") instanceof Number p) pace = p.doubleValue();
        }
        if (pace != null && out.stream().noneMatch(a -> a.contains("분/km"))) {   // "일반 페이스 기준"처럼 숫자 없는 말은 안 셈 (#25)
            String v = pace == Math.floor(pace) ? String.valueOf(pace.intValue()) : String.valueOf(pace);
            out.add(pace >= 12 ? "걷기 기준 " + v + "분/km로 계산했어요." : "예상 시간은 페이스 " + v + "분/km 기준이에요.");
        }
        return out;
    }

    private AgentResult error(String reply, Map<String, Object> toolOutputs, List<String> trace) {
        return new AgentResult(AgentResult.Status.ERROR, reply, List.of(), List.of(), toolOutputs, trace);
    }

    /**
     * 최종 답은 시스템 프롬프트에서 정한 JSON 형식. 앞뒤 텍스트가 섞여도 첫 { ~ 마지막 } 만 읽습니다.
     * 모델이 메모와 함께 JSON을 두 번 쓰는 경우가 있어, 안 읽히면 다음 {부터 다시 읽어 마지막 JSON을 찾습니다.
     */
    private FinalAnswer parseFinalAnswer(String text) {
        int s = text.indexOf('{');
        int e = text.lastIndexOf('}');
        if (s < 0 || e <= s) return null;
        String json = text.substring(s, e + 1);
        FinalAnswer answer = readLastJson(json);
        // 모델이 한글을 유니코드 이스케이프로 쓰다 4자리를 못 채우고 깨뜨리는 경우가 있음 → 깨진 이스케이프만 빼고 한 번 더
        if (answer == null) answer = readLastJson(BROKEN_UNICODE_ESCAPE.matcher(json).replaceAll(""));
        if (answer == null) log.warn("최종 답 JSON 파싱 실패: {}", json);
        return answer;
    }

    /** 끝까지 온전히 읽히고 reply가 있는 JSON. 없으면 null */
    private FinalAnswer readLastJson(String json) {
        for (int i = json.indexOf('{'); i >= 0; i = json.indexOf('{', i + 1)) {
            try {
                FinalAnswer answer = mapper.readValue(json.substring(i), FinalAnswer.class);
                if (answer.reply() != null) return answer;
            } catch (JacksonException ignored) {
                // 다음 {부터 다시
            }
        }
        return null;
    }

    /** 날씨를 여러 번 조회하면 마지막 결과만 화면에 나가므로, 앞에서 받은 특보 경고를 이어 붙임 */
    private static Object keepNotice(Object previous, Object latest) {
        if (!(previous instanceof Map<?, ?> p) || p.get("warningNotice") == null
                || !(latest instanceof Map<?, ?> l) || l.get("warningNotice") != null) return latest;
        Map<Object, Object> out = new LinkedHashMap<>(l);
        out.put("warningNotice", p.get("warningNotice"));
        return out;
    }

    private boolean hasWarning(Object output) {
        return output instanceof Map<?, ?> m && Boolean.TRUE.equals(m.get("warning"));
    }
}
