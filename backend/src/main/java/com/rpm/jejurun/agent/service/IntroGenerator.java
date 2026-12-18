package com.rpm.jejurun.agent.service;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.rpm.jejurun.agent.llm.ChatModel;
import com.rpm.jejurun.config.properties.AppProperties;
import com.rpm.jejurun.course.domain.Course;
import com.rpm.jejurun.course.repository.CourseRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.*;

/**
 * 코스 소개글·경관 포인트를 미리 만들어 data/course_intros.json에 저장합니다 (#26).
 * 화면에 바로 나가지 않고, 사람이 검수한 뒤 build_courses.py가 courses.json에 합칩니다.
 *
 * <pre>
 * cd backend
 * gradlew.bat bootRun --args="--app.generate-intros=true"
 * </pre>
 *
 * 금지 표현이나 숫자가 걸리면 한 번 다시 요청하고, 또 걸리면 그 코스는 저장하지 않습니다.
 * 파일에 이미 있는 코스는 건너뛰므로, 실패한 코스만 채우려면 다시 실행하면 됩니다.
 * 검수: 글을 읽고 고칠 곳은 직접 고친 뒤 reviewed를 true로 바꿉니다. build_courses.py는 reviewed=true만 넣습니다.
 */
@Component
@ConditionalOnProperty(name = "app.generate-intros", havingValue = "true")
public class IntroGenerator implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(IntroGenerator.class);
    static final String FILE = "course_intros.json";
    private static final int MAX_POINTS = 3;
    private static final long PAUSE_MS = 5_000;

    static final String SYSTEM_PROMPT = """
            너는 제주 올레길·한라산둘레길 러닝 서비스의 코스 소개글을 쓰는 작가야.
            사용자 메시지로 받은 코스 자료만 근거로 써. 자료에 없는 장소, 시설, 역사, 숫자는 지어내지 마.

            ## 쓸 것
            - intro: 3~4문장. 제주 자연을 느낄 수 있는 표현으로, 이 코스가 어떤 길인지(바다·숲·오름·마을, 노면, 오르막) 말해.
            - scenicPoints: 경관 포인트 최대 3개. name은 자료의 "경유지" 또는 "볼거리"에 있는 이름을 글자 그대로 써. note는 한 문장.

            ## 지킬 것 (안전 표현 원칙)
            - 숫자(거리, km, 시간, 분, 기온, 높이)를 쓰지 마. 화면이 데이터로 따로 보여 줘.
            - "누구나 쉽게", "완전히 안전한", "안전한 코스" 같은 단정은 쓰지 마. "평탄한 구간이 많아요", "오르막이 한 번 있어요"처럼 사실로만.
            - 밤·야경·해 질 녘 러닝을 권하지 마. "혼자 달려요", "시원하게 달려요", "차가 없어 안전해요", "바위 위를 달리며"도 쓰지 마.
            - 자료에 차량 통행 구간이 있으면 "일부 구간은 차량이 다니는 도로 옆을 지나요"처럼 밝혀.
            - 자료에 늦은 오후 주의가 있으면 "숲이 일찍 어두워지니 늦은 오후에는 들어가지 않는 것이 좋아요"처럼 밝혀.
            - 노면이 바윗길이면 "바윗길은 미끄러울 수 있어 걸어서 지나가세요"처럼 밝혀.

            ## 출력
            아래 JSON만 출력해.
            {"intro": "소개글", "scenicPoints": [{"name": "경유지 이름", "note": "한 문장"}]}
            """;

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Draft(String intro, List<Course.ScenicPoint> scenicPoints) {}

    /** course_intros.json의 코스 한 개 */
    public record Entry(String intro, List<Course.ScenicPoint> scenicPoints, String model, String generatedAt,
                        boolean reviewed) {}

    record IntroFile(Map<String, Entry> courses) {}

    /** 생성 결과. 실패면 entry가 null이고 problems에 이유 */
    record Outcome(Entry entry, List<String> problems) {}

    private final CourseRepository courses;
    private final ChatModel model;
    private final SafetyGuard safety;
    private final AppProperties props;
    private final ConfigurableApplicationContext context;
    private final JsonMapper mapper = JsonMapper.builder()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .enable(SerializationFeature.INDENT_OUTPUT)
            .build();

    public IntroGenerator(CourseRepository courses, ChatModel model, SafetyGuard safety, AppProperties props,
                          ConfigurableApplicationContext context) {
        this.courses = courses;
        this.model = model;
        this.safety = safety;
        this.props = props;
        this.context = context;
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        Path file = Path.of(props.dataDir()).resolve(FILE);
        Map<String, Entry> out = new TreeMap<>(read(file));
        int made = 0, kept = 0;
        List<String> failed = new ArrayList<>();
        boolean first = true;
        for (Course c : courses.findAll()) {
            if (out.containsKey(c.id())) {   // 이미 있으면 그대로 (다시 만들려면 파일에서 그 코스를 지움)
                kept++;
                continue;
            }
            if (!first) Thread.sleep(PAUSE_MS);   // Gemini 무료 티어 분당 요청 한도(429)를 넘지 않게
            first = false;
            Outcome o = generate(c);
            if (o.entry() != null) {
                out.put(c.id(), o.entry());
                made++;
                log.info("소개글 생성: {}", c.id());
            } else {
                failed.add(c.id() + " " + o.problems());
                log.warn("소개글 생성 실패: {} {}", c.id(), o.problems());
            }
        }
        Files.writeString(file, mapper.writeValueAsString(new IntroFile(out)) + "\n");
        log.info("소개글 {}개 생성, 이미 있어 유지 {}개, 실패 {}개 → {}", made, kept, failed.size(), file.toAbsolutePath());
        failed.forEach(f -> log.warn("  실패: {}", f));
        // 서버로 계속 떠 있지 않고 끝냄
        System.exit(SpringApplication.exit(context, () -> failed.isEmpty() ? 0 : 1));
    }

    /** 코스 한 개 생성. 걸리면 걸린 표현을 알려 주고 한 번만 다시 받음 */
    Outcome generate(Course c) {
        try {
            ChatModel.Conversation conv = model.start(SYSTEM_PROMPT, List.of(),
                    List.of(new AgentService.ChatMessage("user", facts(c))));
            Draft draft = parse(conv.next());
            List<String> problems = problems(c, draft);
            if (!problems.isEmpty()) {
                conv.addUserMessage("방금 글에 고칠 점이 있어: " + String.join(", ", problems)
                        + ". 고쳐서 같은 JSON 형식으로 다시 써. " + SafetyGuard.REWRITE_HINT + " 숫자는 쓰지 마.");
                draft = parse(conv.next());
                problems = problems(c, draft);
            }
            if (!problems.isEmpty()) return new Outcome(null, problems);
            return new Outcome(new Entry(draft.intro().strip(), allowedPoints(c, draft), model.name(),
                    LocalDate.now().toString(), false), List.of());
        } catch (RuntimeException e) {
            return new Outcome(null, List.of("AI 호출 실패: " + e.getMessage()));
        }
    }

    /** 모델에 넘기는 코스 자료 (데이터에 있는 것만) */
    static String facts(Course c) {
        Course.Tags t = c.tags();
        List<String> lines = new ArrayList<>();
        lines.add("코스: " + c.name() + " (" + c.officialName() + ")");
        lines.add("유형: " + switch (c.type()) {
            case "FOREST" -> "숲길";
            case "ISLAND" -> "섬";
            default -> "바다";
        });
        if (c.description() != null) lines.add("길 소개: " + c.description());
        if (c.waypoints() != null) lines.add("경유지: " + String.join(", ", c.waypoints()));
        if (t != null) {
            if (t.sights() != null && !t.sights().isEmpty()) lines.add("볼거리: " + String.join(", ", t.sights()));
            if (t.climb() != null) lines.add("오르막: " + Map.of("LOW", "평탄", "MID", "조금", "HIGH", "많음").get(t.climb()));
            if (t.surface() != null) lines.add("노면: " + Map.of("PAVED", "포장길", "ROCKY", "바윗길", "TRAIL", "흙길").get(t.surface()));
            if (t.carTraffic()) lines.add("차량 통행 구간: 있음");
            if (t.lateAfternoonCaution()) lines.add("늦은 오후 주의: 있음");
        }
        return String.join("\n", lines);
    }

    private Draft parse(ChatModel.Reply reply) {
        String text = reply.text();
        int s = text.indexOf('{'), e = text.lastIndexOf('}');
        if (reply.refused() || s < 0 || e <= s) return null;
        try {
            return mapper.readValue(text.substring(s, e + 1), Draft.class);
        } catch (JacksonException ex) {
            return null;
        }
    }

    List<String> problems(Course c, Draft d) {
        if (d == null || d.intro() == null || d.intro().isBlank()) return List.of("JSON 형식이 아니거나 intro가 없음");
        List<String> found = new ArrayList<>(safety.forbiddenFound(d.intro()));
        if (safety.hasNumber(d.intro())) found.add("intro의 숫자");
        for (Course.ScenicPoint p : Optional.ofNullable(d.scenicPoints()).orElse(List.of())) {
            found.addAll(safety.forbiddenFound(p.note()));
            if (safety.hasNumber(p.note())) found.add("scenicPoints의 숫자(" + p.name() + ")");
        }
        return found.stream().distinct().toList();
    }

    /** 경유지·볼거리에 없는 이름은 버림 (지어낸 장소 막기) */
    static List<Course.ScenicPoint> allowedPoints(Course c, Draft d) {
        Set<String> allowed = new HashSet<>(Optional.ofNullable(c.waypoints()).orElse(List.of()));
        if (c.tags() != null && c.tags().sights() != null) allowed.addAll(c.tags().sights());
        return Optional.ofNullable(d.scenicPoints()).orElse(List.of()).stream()
                .filter(p -> p.name() != null && allowed.contains(p.name().strip()) && p.note() != null && !p.note().isBlank())
                .map(p -> new Course.ScenicPoint(p.name().strip(), p.note().strip()))
                .limit(MAX_POINTS)
                .toList();
    }

    private Map<String, Entry> read(Path file) throws Exception {
        if (!Files.exists(file)) return Map.of();
        IntroFile f = mapper.readValue(file.toFile(), IntroFile.class);
        return f.courses() != null ? f.courses() : Map.of();
    }
}
