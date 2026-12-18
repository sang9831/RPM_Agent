package com.rpm.jejurun.agent.tools;

import com.rpm.jejurun.config.properties.AppProperties;
import com.rpm.jejurun.course.repository.CourseRepository;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** 실제 코스 38개로 점수 규칙을 고정 (#16) */
class ScoreCoursesToolTest {

    static ScoreCoursesTool tool;

    @BeforeAll
    static void setUp() throws Exception {
        CourseRepository courses = new CourseRepository(new AppProperties(null, "../data", null, 7.0, null, null));
        courses.load();
        tool = new ScoreCoursesTool(courses);
    }

    @SuppressWarnings("unchecked")
    static List<Map<String, Object>> ranked(Map<String, Object> in) {
        return (List<Map<String, Object>>) ((Map<String, Object>) tool.execute(in)).get("ranked");
    }

    static Map<String, Object> input(Object... kv) {
        Map<String, Object> m = new HashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    @SuppressWarnings("unchecked")
    static List<String> rules(Map<String, Object> row) {
        return ((List<Map<String, Object>>) row.get("factors")).stream().map(f -> (String) f.get("rule")).toList();
    }

    static Map<String, Object> row(List<Map<String, Object>> rows, String id) {
        return rows.stream().filter(r -> id.equals(r.get("id"))).findFirst().orElseThrow();
    }

    @Test
    void 강풍이면_숲길이_바다길보다_위() {
        var r = ranked(input("courseIds", List.of("olle-15b", "olle-15a"), "windMs", 10.0));
        assertThat(r.get(0).get("id")).isEqualTo("olle-15a");
        assertThat(rules(row(r, "olle-15b"))).contains("강풍-바다길");
    }

    @Test
    void 맑고_바람_약하면_바다길_가점_흐리면_없음() {
        assertThat(rules(ranked(input("courseIds", List.of("olle-15b"), "sky", "맑음")).get(0))).contains("맑고 바람 약함-바다길");
        assertThat(rules(ranked(input("courseIds", List.of("olle-15b"), "sky", "흐림")).get(0))).doesNotContain("맑고 바람 약함-바다길");
    }

    @Test
    void 비면_포장_짧은_코스_가점_흙길_감점() {
        var r = ranked(input("courseIds", List.of("olle-10-1", "dulle-1"), "rainProb", 70.0));
        assertThat(rules(row(r, "olle-10-1"))).contains("비-짧은 코스");
        assertThat(rules(row(r, "dulle-1"))).contains("비-바윗길·흙길");
        // 하늘이 "비"여도 비 규칙
        assertThat(rules(ranked(input("courseIds", List.of("dulle-1"), "sky", "비")).get(0))).contains("비-바윗길·흙길");
    }

    @Test
    void 더운_이른_아침이면_해안_장거리_감점_대신_가점() {
        assertThat(rules(ranked(input("courseIds", List.of("olle-14"), "tempC", 30.0)).get(0))).contains("더위-그늘 없는 해안 장거리");
        assertThat(rules(ranked(input("courseIds", List.of("olle-14"), "tempC", 30.0, "timeOfDay", "SUNRISE")).get(0)))
                .contains("더위-이른 아침 해안").doesNotContain("더위-그늘 없는 해안 장거리");
    }

    @Test
    @SuppressWarnings("unchecked")
    void 일몰이면_서쪽_해안_가점_숲길_제외() {
        Map<String, Object> out = (Map<String, Object>) tool.execute(input("courseIds", List.of("olle-14", "olle-15a"), "timeOfDay", "SUNSET"));
        var r = (List<Map<String, Object>>) out.get("ranked");
        assertThat(r).extracting(m -> m.get("id")).containsExactly("olle-14");
        assertThat(rules(r.get(0))).contains("일몰-서쪽 해안");
        assertThat(out.get("excluded").toString()).contains("olle-15a");
    }

    @Test
    void 바다_선호면_실제_해안_구간이_긴_코스가_위() {
        // 둘 다 type SEA지만 2코스는 해안 비율이 낮고(내륙 들판), 5코스는 거의 해안
        var r = ranked(input("courseIds", List.of("olle-2", "olle-5"), "preferCoast", true, "distanceKm", 5.0, "sky", "흐림"));
        assertThat(r.get(0).get("id")).isEqualTo("olle-5");
        assertThat((double) row(r, "olle-5").get("coastRatio")).isGreaterThan(0.8);
        assertThat(rules(row(r, "olle-5"))).contains("바다 선호-해안 구간 충분");
        // 14코스는 절반이 내륙이지만 5km 해안 구간은 있음 → 가점
        var r14 = ranked(input("courseIds", List.of("olle-14"), "preferCoast", true, "distanceKm", 5.0));
        assertThat((double) r14.get(0).get("coastRatio")).isGreaterThan(0.8);
    }

    @Test
    void 점수가_같으면_들어온_순서_유지_점수는_근거의_합() {
        var r = ranked(input("courseIds", List.of("dulle-2", "dulle-1", "dulle-3")));
        assertThat(r).extracting(m -> m.get("id")).containsExactly("dulle-2", "dulle-1", "dulle-3");
        var w = ranked(input("courseIds", List.of("olle-15b"), "windMs", 10.0, "season", "SUMMER"));
        assertThat(w.get(0).get("score")).isEqualTo(-2 + 1);
    }

    @Test
    void 바람_9_강수확률_60_기온_기준은_그_값부터() {   // #19
        assertThat(rules(ranked(input("courseIds", List.of("olle-15b"), "windMs", 9)).get(0))).contains("강풍-바다길");
        assertThat(rules(ranked(input("courseIds", List.of("olle-15b"), "windMs", 8.9)).get(0))).doesNotContain("강풍-바다길");
        assertThat(rules(ranked(input("courseIds", List.of("dulle-1"), "rainProb", 60)).get(0))).contains("비-바윗길·흙길");
        assertThat(rules(ranked(input("courseIds", List.of("dulle-1"), "rainProb", 59)).get(0))).doesNotContain("비-바윗길·흙길");
        double hot = com.rpm.jejurun.config.properties.ScoreProperties.defaults().hotC();
        assertThat(rules(ranked(input("courseIds", List.of("dulle-1"), "tempC", hot)).get(0))).contains("더위-숲길");
        assertThat(rules(ranked(input("courseIds", List.of("dulle-1"), "tempC", hot - 0.1)).get(0))).doesNotContain("더위-숲길");
    }

    @Test
    void 후보가_없거나_없는_코스면_빈_순위_많으면_3개까지() {   // #19
        assertThat(ranked(input("courseIds", List.of()))).isEmpty();
        assertThat(ranked(input("courseIds", List.of("olle-99")))).isEmpty();
        assertThat(ranked(input("courseIds", List.of("olle-1", "olle-2", "olle-3a", "olle-4")))).hasSize(3);
    }

    @Test
    void 바다_구간은_거리가_0이거나_코스보다_길면_코스_전체로_본다() {   // #19
        Object whole = ranked(input("courseIds", List.of("olle-14"), "preferCoast", true)).get(0).get("coastRatio");
        for (double km : new double[]{0, 1000}) {
            assertThat(ranked(input("courseIds", List.of("olle-14"), "preferCoast", true, "distanceKm", km)).get(0).get("coastRatio"))
                    .as(km + "km").isEqualTo(whole);
        }
    }
}
