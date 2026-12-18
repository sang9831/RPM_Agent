package com.rpm.jejurun.agent.service;

import com.rpm.jejurun.agent.tools.AgentTool;
import com.rpm.jejurun.agent.llm.ChatModel;
import com.rpm.jejurun.course.domain.Course;
import com.rpm.jejurun.course.repository.CourseRepository;
import com.rpm.jejurun.support.TestData;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** 소개글 생성 (#26). 샘플 코스 olle-14(경유지: 저지예술정보화마을, 월령포구, 협재해수욕장, 한림항) */
class IntroGeneratorTest {

    static Course olle14;

    @BeforeAll
    static void load() throws Exception {
        CourseRepository repo = new CourseRepository(TestData.props());
        repo.load();
        olle14 = repo.findById("olle-14").orElseThrow();
    }

    /** 정해 둔 답을 차례로 돌려주는 가짜 모델. 다시 요청한 메시지를 기록 */
    static class ScriptedModel implements ChatModel {
        final Deque<String> replies = new ArrayDeque<>();
        final List<String> userMessages = new ArrayList<>();
        String firstPrompt;

        ScriptedModel(String... replies) {
            this.replies.addAll(List.of(replies));
        }

        @Override public String name() { return "fake/model"; }

        @Override
        public Conversation start(String systemPrompt, List<AgentTool> tools, List<AgentService.ChatMessage> history) {
            firstPrompt = history.getFirst().content();
            return new Conversation() {
                @Override public Reply next() { return new Reply(replies.removeFirst(), List.of(), false); }
                @Override public void addToolResults(List<ToolResult> results) {}
                @Override public void addUserMessage(String text) { userMessages.add(text); }
            };
        }
    }

    private static IntroGenerator generator(ChatModel model) {
        return new IntroGenerator(null, model, new SafetyGuard(), TestData.props(), null);
    }

    private static final String GOOD = """
            {"intro": "저지 마을을 지나 바다로 이어지는 길이에요. 협재의 맑은 바다가 펼쳐져요. 평탄한 구간이 많아요.",
             "scenicPoints": [{"name": "협재해수욕장", "note": "에메랄드빛 바다가 보여요."},
                              {"name": "지어낸 전망대", "note": "멋진 곳이에요."}]}
            """;

    @Test
    void 경유지에_없는_경관_포인트는_버리고_검수_전으로_저장한다() {
        IntroGenerator.Outcome o = generator(new ScriptedModel(GOOD)).generate(olle14);
        assertThat(o.problems()).isEmpty();
        assertThat(o.entry().intro()).startsWith("저지 마을을");
        assertThat(o.entry().scenicPoints()).extracting(Course.ScenicPoint::name).containsExactly("협재해수욕장");
        assertThat(o.entry().reviewed()).isFalse();
        assertThat(o.entry().model()).isEqualTo("fake/model");
    }

    @Test
    void 코스_자료에는_경유지와_볼거리가_들어간다() {
        ScriptedModel model = new ScriptedModel(GOOD);
        generator(model).generate(olle14);
        assertThat(model.firstPrompt).contains("경유지: 저지예술정보화마을", "볼거리: 협재해수욕장");
    }

    @Test
    void 금지_표현이나_숫자가_있으면_한_번_다시_받는다() {
        String bad = GOOD.replace("평탄한 구간이 많아요.", "누구나 쉽게 7km를 달려요.");
        ScriptedModel model = new ScriptedModel(bad, GOOD);
        IntroGenerator.Outcome o = generator(model).generate(olle14);
        assertThat(model.userMessages).singleElement().asString().contains("누구나쉽게", "intro의 숫자");
        assertThat(o.entry().intro()).contains("평탄한 구간이 많아요");
    }

    @Test
    void 다시_받아도_걸리면_저장하지_않는다() {
        String bad = GOOD.replace("평탄한 구간이 많아요.", "밤에 달리기 좋은 길이에요.");
        IntroGenerator.Outcome o = generator(new ScriptedModel(bad, bad)).generate(olle14);
        assertThat(o.entry()).isNull();
        assertThat(o.problems()).contains("밤에달리기좋은");
    }

    @Test
    void JSON이_아니면_실패로_남긴다() {
        IntroGenerator.Outcome o = generator(new ScriptedModel("소개글입니다", "여전히 글")).generate(olle14);
        assertThat(o.entry()).isNull();
    }
}
