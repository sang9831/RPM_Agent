package com.rpm.jejurun.agent.service;

import com.rpm.jejurun.agent.dto.AgentResult;
import com.rpm.jejurun.agent.dto.ConversationContext;
import com.anthropic.client.AnthropicClient;
import com.anthropic.models.messages.MessageParam;
import com.rpm.jejurun.support.FakeAnthropic;
import com.rpm.jejurun.support.TestData;
import com.rpm.jejurun.weather.service.WeatherService;
import com.rpm.jejurun.weather.service.WeatherWarningService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.when;

/**
 * 스프링 컨텍스트 전체를 띄우되 Claude API는 FakeAnthropic으로 바꿔서, API 키 없이 에이전트 루프를 돌려 봅니다.
 * 코스 데이터는 샘플 3개(olle-14, olle-15b, dulle-1)입니다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class AgentServiceTest {

    @DynamicPropertySource
    static void testData(DynamicPropertyRegistry registry) {
        registry.add("app.data-dir", () -> TestData.dataDir().toString());
        // backend/.env에 Gemini 키가 있어도 이 테스트는 가짜 Claude로 돌림
        registry.add("app.agent.provider", () -> "anthropic");
        // backend/.env에 DB 접속 정보가 있어도 샘플 파일로 돌림
        registry.add("app.db.url", () -> "");
    }

    @MockitoBean
    AnthropicClient anthropicClient;

    /** 테스트 중 실제 기상청 API를 부르지 않도록 */
    @MockitoBean
    WeatherService weatherService;

    @MockitoBean
    WeatherWarningService weatherWarnings;

    @Autowired
    AgentService agent;

    private FakeAnthropic fake;

    @BeforeEach
    void setUp() {
        fake = new FakeAnthropic(anthropicClient);
    }

    private static List<AgentService.ChatMessage> ask(String text) {
        return List.of(new AgentService.ChatMessage("user", text));
    }

    @Test
    void 최종_JSON_답에서_목록에_없는_코스는_버린다() {
        fake.text("""
                {"status": "OK", "reply": "서쪽 바다 코스예요.", "assumptions": ["오늘 오전 출발로 가정"],
                 "recommendations": [
                   {"courseId": "olle-14", "reason": "평탄한 해안길"},
                   {"courseId": "olle-99", "reason": "없는 코스"}
                 ]}
                """);

        AgentResult result = agent.run(ask("서쪽 바다 보면서 달리고 싶어요"));

        assertThat(result.status()).isEqualTo(AgentResult.Status.OK);
        assertThat(result.reply()).isEqualTo("서쪽 바다 코스예요.");
        assertThat(result.assumptions()).containsExactly("오늘 오전 출발로 가정");
        assertThat(result.recommendations()).extracting(AgentResult.Recommendation::courseId)
                .containsExactly("olle-14");
        assertThat(fake.requests()).hasSize(1);
    }

    @Test
    void 도구를_부르면_결과를_돌려주고_다음_답을_받는다() {
        fake.toolUse("search_courses", Map.of("types", List.of("SEA"), "region", "JEJU_WEST"))
            .text("""
                {"status": "OK", "reply": "한림 쪽 코스예요.",
                 "recommendations": [{"courseId": "olle-15b", "reason": "한림항 출발"}]}
                """);

        AgentResult result = agent.run(ask("한림 근처 바다 코스"));

        assertThat(result.status()).isEqualTo(AgentResult.Status.OK);
        assertThat(result.trace()).containsExactly("search_courses");
        assertThat(result.toolOutputs()).containsKey("search_courses");
        assertThat(result.recommendations()).extracting(AgentResult.Recommendation::courseId)
                .containsExactly("olle-15b");

        // 두 번째 요청: 사용자 질문 → 도구 호출(assistant) → 도구 결과(user)
        List<MessageParam> second = fake.requests().get(1).messages();
        assertThat(second).hasSize(3);
        MessageParam toolResult = second.get(2);
        assertThat(toolResult.role()).isEqualTo(MessageParam.Role.USER);
        assertThat(toolResult.content().asContentBlockParams())
                .anySatisfy(block -> assertThat(block.isToolResult()).isTrue());
        assertThat(fake.remaining()).isZero();
    }

    @Test
    void 직전_추천과_조건_요약을_돌려준다() {
        fake.toolUse("cut_route", Map.of("courseIds", List.of("olle-14", "olle-15b"), "distanceKm", 5, "roundTrip", true, "preferCoast", true))
            .text("""
                {"status": "OK", "reply": "바다 코스 두 개예요.",
                 "recommendations": [{"courseId": "olle-14", "reason": "해안"}, {"courseId": "olle-15b", "reason": "해안"}]}
                """);

        AgentResult result = agent.run(ask("한림 바다 5km 왕복"));

        assertThat(result.context()).startsWith(ConversationContext.HEADER)
                .contains("1. olle-14 올레 14코스 · ", "2. olle-15b ", "km 왕복")  // 샘플 데이터에는 해안 거리가 없어 바다 비율은 빠짐
                .contains("cut_route 입력: ", "\"distanceKm\":5", "\"preferCoast\":true")
                .doesNotContain("courseIds");
    }

    @Test
    void 추천도_도구도_없으면_요약이_없다() {
        fake.text("""
                {"status": "NEED_CLARIFICATION", "reply": "어느 지역에서 달리실 건가요?", "recommendations": []}
                """);
        assertThat(agent.run(ask("달리고 싶어")).context()).isNull();
    }

    @Test
    void 무엇을_되묻는지는_되묻기일_때만_아는_값으로_돌려준다() {
        fake.text("{\"status\": \"NEED_CLARIFICATION\", \"ask\": \"REGION\", \"reply\": \"어느 동네 근처인가요?\", \"recommendations\": []}");
        assertThat(agent.run(ask("근처에서 5km")).ask()).isEqualTo(AgentResult.Ask.REGION);

        fake.text("{\"status\": \"NEED_CLARIFICATION\", \"ask\": \"DISTANCE\", \"reply\": \"몇 km요?\", \"recommendations\": []}");
        assertThat(agent.run(ask("달리고 싶어")).ask()).isNull();

        fake.text("{\"status\": \"OK\", \"ask\": \"COURSE\", \"reply\": \"바다 코스예요.\", \"recommendations\": []}");
        assertThat(agent.run(ask("한림")).ask()).isNull();
    }

    @Test
    void 이어지는_대화에서_요약을_담은_history를_모델에_그대로_넘긴다() {
        fake.text("""
                {"status": "OK", "reply": "5km로 줄였어요.", "recommendations": [{"courseId": "olle-14", "reason": "해안"}]}
                """);
        String previous = "바다 코스예요.\n\n" + ConversationContext.HEADER + "\n화면 카드 (번호 순서):\n1. olle-14 올레 14코스 · 7.0km";
        agent.run(List.of(
                new AgentService.ChatMessage("user", "한림 바다 7km"),
                new AgentService.ChatMessage("assistant", previous),
                new AgentService.ChatMessage("user", "조금 더 짧게")));

        assertThat(fake.requests().get(0).messages().toString()).contains("1. olle-14 올레 14코스 · 7.0km");
    }

    @Test
    void 깨진_유니코드_이스케이프는_고쳐서_읽고_못_읽으면_JSON_원문을_보내지_않는다() {
        // \\uc77 처럼 4자리가 아닌 이스케이프 (Gemini가 가끔 만듦)
        fake.text("{\"status\": \"OK\", \"reply\": \"\\ud55c\\ub9bc \\uc77 \uCF54\uC2A4\", \"recommendations\": []}");
        assertThat(agent.run(ask("한림")).reply()).isEqualTo("\uD55C\uB9BC  \uCF54\uC2A4");

        fake.text("{\"status\": \"OK\", \"reply\": \"끝나지 않은 JSON");
        assertThat(agent.run(ask("한림")).reply()).isEqualTo(AgentService.MODEL_FAILED);
    }

    @Test
    void 메모와_함께_JSON을_두_번_쓴_답은_마지막_JSON만_읽는다() {
        String first = GOOD_REASON.replace("바다 코스예요.", "처음 답이에요.");
        fake.text("차량 통행 구간(carTraffic)이 있으므로 안내해야 한다.\n```json\n" + first
                + "```\n잠깐, 지침: reason에는 숫자를 쓰지 마. 맞춰서 작성.```json\n" + GOOD_REASON + "```");
        AgentResult result = agent.run(ask("제주시 근처 코스"));
        assertThat(result.reply()).isEqualTo("바다 코스예요.");
        assertThat(result.recommendations()).extracting(AgentResult.Recommendation::courseId).containsExactly("olle-15b");
    }

    @Test
    void 메모가_앞에_붙은_깨진_JSON도_원문을_보내지_않는다() {
        fake.text("안내해야 한다.\n```json\n{\"status\": \"OK\", \"reply\": \"끝나지 않은");
        assertThat(agent.run(ask("한림")).reply()).isEqualTo(AgentService.MODEL_FAILED);
    }

    @Test
    void 페이스_기준과_짧은_코스_안내는_서버가_붙인다() {
        fake.toolUse("cut_route", Map.of("courseIds", List.of("olle-15b"), "distanceKm", 30))
            .text("""
                {"status": "OK", "reply": "바다 코스예요.", "assumptions": [],
                 "recommendations": [{"courseId": "olle-15b", "reason": "해안"}]}
                """);
        AgentResult result = agent.run(ask("애월 30km"));
        assertThat(result.assumptions())
                .anySatisfy(a -> assertThat(a).contains("올레 15-B코스는 코스 전체가 원하는 거리보다").contains("짧아요"))
                .anySatisfy(a -> assertThat(a).contains("페이스 7분/km 기준"));
    }

    @Test
    void cut_route를_두_번_불러도_앞_코스의_구간_정보가_남는다() {   // #21
        fake.toolUse("cut_route", Map.of("courseIds", List.of("olle-14"), "distanceKm", 5))
            .toolUse("cut_route", Map.of("courseIds", List.of("olle-15b"), "distanceKm", 5))
            .text("""
                {"status": "OK", "reply": "두 코스예요.", "assumptions": [],
                 "recommendations": [{"courseId": "olle-14", "reason": "a"}, {"courseId": "olle-15b", "reason": "b"}]}
                """);
        AgentResult result = agent.run(ask("애월 5km"));
        Map<Object, Object> segments = (Map<Object, Object>) ((Map<?, ?>) result.toolOutputs().get("cut_route")).get("segments");
        assertThat(segments.keySet()).containsExactlyInAnyOrder("olle-14", "olle-15b");
    }

    @Test
    void 같은_입력을_반복해_멈추면_마지막_score_courses_상위_코스로_추천을_채운다() {   // #22
        Map<String, Object> score = Map.of("courseIds", List.of("olle-14", "olle-15b"), "windMs", 12, "sky", "맑음");
        fake.toolUse("score_courses", score).toolUse("score_courses", score);
        AgentResult result = agent.run(ask("애월 달리기"));
        assertThat(result.status()).isEqualTo(AgentResult.Status.LIMIT_REACHED);
        assertThat(result.recommendations()).isNotEmpty().hasSizeLessThanOrEqualTo(3)
                .allSatisfy(r -> assertThat(r.reason()).isNotBlank());
        assertThat(result.recommendations().get(0).courseId()).isEqualTo(topRanked(result));
    }

    @Test
    void score_courses가_없으면_search_courses_결과로_추천을_채운다() {   // #22
        Map<String, Object> search = Map.of("region", "JEJU_WEST");
        fake.toolUse("search_courses", search).toolUse("search_courses", search);
        AgentResult result = agent.run(ask("제주 서쪽 달리기"));
        assertThat(result.status()).isEqualTo(AgentResult.Status.LIMIT_REACHED);
        assertThat(result.recommendations()).isNotEmpty().hasSizeLessThanOrEqualTo(3);
    }

    @Test
    void 도구를_실행하기_전에_도구_이름을_차례로_알려_준다() {   // #24
        fake.toolUse("search_courses", Map.of("region", "JEJU_WEST"))
            .toolUse("cut_route", Map.of("courseIds", List.of("olle-15b"), "distanceKm", 5))
            .text(GOOD_REASON);
        List<String> seen = new java.util.ArrayList<>();
        agent.run(ask("애월 5km"), seen::add);
        assertThat(seen).containsExactly("search_courses", "cut_route");
    }

    private static final String BAD_REASON = """
            {"status": "OK", "reply": "바다 코스예요.", "assumptions": [],
             "recommendations": [{"courseId": "olle-15b", "reason": "차가 거의 없어 안전하고 시원하게 달려요"}]}
            """;
    private static final String GOOD_REASON = """
            {"status": "OK", "reply": "바다 코스예요.", "assumptions": [],
             "recommendations": [{"courseId": "olle-15b", "reason": "바다를 따라 평탄하게 이어져요"}]}
            """;

    @Test
    void 금지_표현이_걸리면_한_번_다시_받아_고친_답을_쓴다() {   // #23
        fake.text(BAD_REASON).text(GOOD_REASON);
        AgentResult result = agent.run(ask("애월 바다"));
        assertThat(result.recommendations()).singleElement()
                .satisfies(r -> assertThat(r.reason()).isEqualTo("바다를 따라 평탄하게 이어져요"));
    }

    @Test
    void 다시_받은_답도_걸리면_대체_문구로_바꾼다() {   // #23
        fake.text(BAD_REASON).text(BAD_REASON);
        AgentResult result = agent.run(ask("애월 바다"));
        assertThat(result.recommendations()).singleElement()
                .satisfies(r -> assertThat(r.reason()).contains("해가 지기 전에").doesNotContain("시원하게"));
    }

    @Test
    void 차_없는_길을_물으면_AI가_빠뜨려도_서버가_안내를_붙인다() {
        for (String s : List.of("저지리 근처 차도 없는 올레길 추천해줘", "서귀포 근처 차 안 다니는 숲길 5km",
                "가파도는 차 없지?", "애월 바다 5km, 차도 옆은 싫어요", "차가 다니지 않는 길", "차없는 길", "차안다니는 코스")) {
            fake.text(GOOD_REASON);
            assertThat(agent.run(ask(s)).assumptions()).as(s).contains(AgentService.CAR_NOTE);
        }
        for (String s : List.of("애월 바다 5km", "주차 없는 곳", "차가 없어서 버스로 가요", "차가운 바람 없는 코스")) {
            fake.text(GOOD_REASON);
            assertThat(agent.run(ask(s)).assumptions()).as(s).doesNotContain(AgentService.CAR_NOTE);
        }
    }

    @Test
    void 추천_이유에_숫자가_있으면_다시_받고_또_있으면_숫자_없는_문구로_바꾼다() {   // #23
        String withNumber = GOOD_REASON.replace("바다를 따라 평탄하게 이어져요", "풍속 9m/s라 7km 달리기 좋아요");
        fake.text(withNumber).text(withNumber);
        AgentResult result = agent.run(ask("애월 바다"));
        assertThat(result.recommendations()).singleElement()
                .satisfies(r -> assertThat(r.reason()).doesNotContain("9m/s").doesNotContain("7km"));
    }

    private static final String PLAN_ONLY = """
            {"status": "OK", "reply": "geocode_place로 위치를 확인하고 search_courses로 코스를 검색하겠습니다.", "recommendations": []}
            """;

    @Test
    void 도구_없이_계획만_답하면_한_번_다시_요청해_추천을_받는다() {
        fake.text(PLAN_ONLY)
            .toolUse("search_courses", Map.of("region", "JEJU_WEST"))
            .text(GOOD_REASON);
        AgentResult result = agent.run(ask("내일 아침 8시 협재해수욕장 근처에서 바다 보며 5km 왕복"));
        assertThat(result.status()).isEqualTo(AgentResult.Status.OK);
        assertThat(result.reply()).isEqualTo("바다 코스예요.");
        assertThat(result.trace()).containsExactly("search_courses");
        assertThat(result.recommendations()).hasSize(1);
        assertThat(fake.requests().get(1).messages().getLast().role()).isEqualTo(MessageParam.Role.USER);
        assertThat(fake.remaining()).isZero();
    }

    @Test
    void 다시_요청해도_계획만_답하면_도구_이름_대신_안내를_보낸다() {
        fake.text(PLAN_ONLY).text(PLAN_ONLY).text(PLAN_ONLY);
        AgentResult result = agent.run(ask("협재 5km"));
        assertThat(result.status()).isEqualTo(AgentResult.Status.ERROR);
        assertThat(result.reply()).isEqualTo(AgentService.MODEL_FAILED);
        assertThat(fake.requests()).hasSize(3);
    }

    @Test
    void 메모만_두_번_보내도_한_번_더_요청해_답을_받는다() {
        fake.toolUse("search_courses", Map.of("region", "JEJU_WEST"))
            .text("거리를 지정하지 않았으므로, cut_route를 부르지 않고 추천한다.\n지침:\n- JSON 출력.")
            .text("아직 부르지 않은 도구가 필요한지 판단하자. cut_route는 부르지 않는 것이 맞다.")
            .text(GOOD_REASON);
        AgentResult result = agent.run(ask("애월 바다"));
        assertThat(result.status()).isEqualTo(AgentResult.Status.OK);
        assertThat(result.reply()).isEqualTo("바다 코스예요.");
    }

    @Test
    void 다시_요청한_뒤_도구_이름_없는_메모가_와도_화면에_보내지_않는다() {
        fake.toolUse("search_courses", Map.of("region", "JEJU_WEST"))
            .text("cut_route를 부르지 않고 추천한다.")
            .text("지침: JSON으로 답한다.")
            .text("지침: JSON으로 답한다.");
        AgentResult result = agent.run(ask("애월 바다"));
        assertThat(result.status()).isEqualTo(AgentResult.Status.LIMIT_REACHED);
        assertThat(result.reply()).doesNotContain("지침");
    }

    @Test
    void 도구_이름이_메모에만_있으면_뒤의_JSON을_바로_쓴다() {
        fake.text("cut_route는 부르지 않는다.\n" + GOOD_REASON);
        AgentResult result = agent.run(ask("애월 바다"));
        assertThat(result.reply()).isEqualTo("바다 코스예요.");
        assertThat(fake.requests()).hasSize(1);
    }

    @Test
    void 도구_이름이_든_답을_다시_받지_못하면_도구_결과로_추천을_채운다() {
        fake.toolUse("search_courses", Map.of("region", "JEJU_WEST"))
            .text(GOOD_REASON.replace("바다 코스예요.", "search_courses로 찾은 코스예요."))
            .failure(new IllegalStateException("429"));
        AgentResult result = agent.run(ask("애월 바다"));
        assertThat(result.status()).isEqualTo(AgentResult.Status.LIMIT_REACHED);
        assertThat(result.reply()).doesNotContain("search_courses");
        assertThat(result.recommendations()).isNotEmpty();
    }

    @Test
    void 도구_없이도_맞는_답은_다시_요청하지_않는다() {
        for (String reply : List.of("안녕하세요! 어떤 코스를 찾으세요?", "제주 밖 지역은 다루지 않아요.")) {
            int before = fake.requests().size();
            fake.text("{\"status\": \"OK\", \"reply\": \"" + reply + "\", \"recommendations\": []}");
            assertThat(agent.run(ask("안녕")).reply()).isEqualTo(reply);
            assertThat(fake.requests()).hasSize(before + 1);
        }
    }

    private static String topRanked(AgentResult result) {
        List<?> ranked = (List<?>) ((Map<?, ?>) result.toolOutputs().get("score_courses")).get("ranked");
        return (String) ((Map<?, ?>) ranked.get(0)).get("id");
    }

    @Test
    void 숫자_없는_페이스_가정이면_서버가_페이스_기준을_붙인다() {
        fake.toolUse("cut_route", Map.of("courseIds", List.of("olle-15b"), "distanceKm", 5))
            .text("""
                {"status": "OK", "reply": "바다 코스예요.", "assumptions": ["일반적인 러닝 페이스 기준이에요"],
                 "recommendations": [{"courseId": "olle-15b", "reason": "해안"}]}
                """);
        assertThat(agent.run(ask("애월 5km")).assumptions()).anySatisfy(a -> assertThat(a).contains("분/km"));
    }

    @Test
    void 신청을_취소했다고_답하면_취소할_수_없다는_안내로_바꾼다() {
        fake.text("""
            {"status": "OK", "reply": "네, 기어 드롭 신청은 취소되었습니다.", "recommendations": []}
            """);
        assertThat(agent.run(ask("취소할게요")).reply()).isEqualTo(AgentService.CANNOT_CANCEL);

        fake.text("""
            {"status": "OK", "reply": "기어 드롭 초안을 취소하고 코스만 안내할게요.", "recommendations": []}
            """);
        assertThat(agent.run(ask("안 빌릴게요")).reply()).isEqualTo("기어 드롭 초안을 취소하고 코스만 안내할게요.");
    }

    @Test
    void JSON이_아닌_답은_그대로_reply로_돌려준다() {
        fake.text("어느 지역에서 달리실 건가요?");

        AgentResult result = agent.run(ask("달리고 싶어요"));

        assertThat(result.status()).isEqualTo(AgentResult.Status.OK);
        assertThat(result.reply()).isEqualTo("어느 지역에서 달리실 건가요?");
        assertThat(result.recommendations()).isEmpty();
    }

    @Test
    void 거절_응답이면_ERROR() {
        fake.refusal();

        AgentResult result = agent.run(ask("..."));

        assertThat(result.status()).isEqualTo(AgentResult.Status.ERROR);
    }

    @Test
    void 기상특보가_있으면_추천을_멈춘다() {
        when(weatherService.forecast(anyDouble(), anyDouble(), any()))
                .thenReturn(Map.of("forecastAvailable", true, "warning", false));
        when(weatherWarnings.check(anyDouble(), anyDouble(), any()))
                .thenReturn(Map.of("warning", true, "warningType", "제주시서부 강풍주의보", "warningChecked", true));
        fake.toolUse("get_weather", Map.of("lat", 33.42, "lng", 126.26, "datetime", "2026-12-17T07:00"));

        AgentResult result = agent.run(ask("내일 아침 한림에서 달리기"));

        assertThat(result.status()).isEqualTo(AgentResult.Status.WEATHER_WARNING);
        assertThat(result.recommendations()).isEmpty();
        assertThat(result.toolOutputs().get("get_weather").toString()).contains("제주시서부 강풍주의보");
        assertThat(fake.requests()).hasSize(1);   // 특보를 받은 뒤 모델을 다시 부르지 않음
    }

    @Test
    void 특보_경고만_있으면_추천하고_날씨를_다시_조회해도_경고를_남긴다() {
        when(weatherService.forecast(anyDouble(), anyDouble(), any()))
                .thenReturn(Map.of("forecastAvailable", true, "warning", false));
        when(weatherWarnings.check(anyDouble(), anyDouble(), any()))
                .thenReturn(Map.of("warning", false, "warningChecked", true, "warningNotice", "지금 강풍주의보가 발효 중이에요."))
                .thenReturn(Map.of("warning", false, "warningChecked", true));
        fake.toolUse("get_weather", Map.of("lat", 33.42, "lng", 126.26, "datetime", "2026-12-18T07:00"))
            .toolUse("get_weather", Map.of("lat", 33.30, "lng", 126.80, "datetime", "2026-12-18T07:00"))
            .text("""
                {"status": "OK", "reply": "한림 쪽 코스예요.", "assumptions": [],
                 "recommendations": [{"courseId": "olle-15b", "reason": "한림항 출발"}]}
                """);

        AgentResult result = agent.run(ask("모레 아침 한림에서 달리기"));

        assertThat(result.status()).isEqualTo(AgentResult.Status.OK);
        assertThat(result.recommendations()).hasSize(1);
        assertThat(result.toolOutputs().get("get_weather").toString()).contains("지금 강풍주의보가 발효 중이에요.");
    }

    @Test
    void AI_호출이_실패하면_500_대신_ERROR와_안내() {
        when(weatherService.forecast(anyDouble(), anyDouble(), any()))
                .thenReturn(Map.of("forecastAvailable", true, "warning", false));
        when(weatherWarnings.check(anyDouble(), anyDouble(), any()))
                .thenReturn(Map.of("warning", false, "warningChecked", true));
        fake.toolUse("get_weather", Map.of("lat", 33.42, "lng", 126.26))
            .failure(new IllegalStateException("request timed out"));

        AgentResult result = agent.run(ask("한림에서 달리기"));

        assertThat(result.status()).isEqualTo(AgentResult.Status.ERROR);
        assertThat(result.reply()).isEqualTo(AgentService.MODEL_FAILED);
        assertThat(result.toolOutputs()).containsKey("get_weather");   // 그때까지 받은 날씨는 화면에 보여 줄 수 있음
    }

    @Test
    void 특보를_확인하지_못했으면_서버가_안내를_붙인다() {
        when(weatherService.forecast(anyDouble(), anyDouble(), any()))
                .thenReturn(Map.of("forecastAvailable", true, "warning", false));
        when(weatherWarnings.check(anyDouble(), anyDouble(), any()))
                .thenReturn(Map.of("warning", false, "warningChecked", false, "warningMessage", WeatherWarningService.CHECK_FAILED));
        fake.toolUse("get_weather", Map.of("lat", 33.42, "lng", 126.26))
            .text("""
                {"status": "OK", "reply": "한림 쪽 코스예요.", "assumptions": ["오늘 오전 출발로 가정"],
                 "recommendations": [{"courseId": "olle-15b", "reason": "한림항 출발"}]}
                """);

        AgentResult result = agent.run(ask("한림에서 달리기"));

        assertThat(result.status()).isEqualTo(AgentResult.Status.OK);
        assertThat(result.assumptions()).containsExactly("오늘 오전 출발로 가정", WeatherWarningService.CHECK_FAILED);
    }

    @Test
    void 요청마다_오늘_날짜를_알려준다() {
        java.time.Clock clock = java.time.Clock.fixed(
                java.time.LocalDateTime.of(2026, 12, 16, 13, 45, 30).atZone(WeatherService.KST).toInstant(), WeatherService.KST);
        assertThat(AgentService.now(clock))
                .contains("지금은 2026-12-16 (수) 13:45, 한국 시간이야.", "내일은 2026-12-17, 모레는 2026-12-18야.");

        agent.setClock(clock);
        try {
            fake.text("어느 지역에서 달리실 건가요?");
            agent.run(ask("내일 아침 달리고 싶어요"));
            assertThat(fake.requests().getFirst().system().orElseThrow().toString()).contains("내일은 2026-12-17");
        } finally {
            agent.setClock(java.time.Clock.system(WeatherService.KST));
        }
    }
}
