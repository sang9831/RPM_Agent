package com.rpm.jejurun.agent.tools;

import com.rpm.jejurun.config.properties.AppProperties;
import com.rpm.jejurun.config.properties.ScoreProperties;
import com.rpm.jejurun.course.repository.CourseRepository;
import com.rpm.jejurun.rpm.RpmDataRepository;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 실제 코스 38개로 장비 기본값 규칙을 고정 (#18) */
class SuggestGearToolTest {

    static CourseRepository courses;
    static RpmDataRepository rpm;

    @BeforeAll
    static void setUp() throws Exception {
        AppProperties props = new AppProperties(null, "../data", null, 7.0, null, null);
        courses = new CourseRepository(props);
        courses.load();
        rpm = new RpmDataRepository(props);
        rpm.load();
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> suggest(Map<String, Object> in) {
        return (Map<String, Object>) new SuggestGearTool(courses, rpm, ScoreProperties.defaults()).execute(in);
    }

    @SuppressWarnings("unchecked")
    static List<Map<String, String>> items(Map<String, Object> in) {
        return (List<Map<String, String>>) suggest(in).get("items");
    }

    static List<String> ids(Map<String, Object> in) {
        return items(in).stream().map(i -> i.get("gearId")).toList();
    }

    @Test
    void 둘레길_곶자왈_바윗길은_흙길용_신발_포장길은_로드화() {
        for (String id : List.of("dulle-1", "olle-11", "olle-14-1", "olle-12")) {
            assertThat(ids(Map.of("courseId", id, "distanceKm", 5))).as(id).containsExactly("shoes-trail");
        }
        assertThat(ids(Map.of("courseId", "olle-15b", "distanceKm", 5))).containsExactly("shoes-road");
    }

    @Test
    void 바다길과_섬은_바람_9부터_겉옷_숲길은_아님() {
        for (String id : List.of("olle-15b", "olle-10-1")) {
            assertThat(ids(Map.of("courseId", id, "distanceKm", 5, "windMs", 9, "rainProb", 0))).as(id).contains("windbreaker");
            assertThat(ids(Map.of("courseId", id, "distanceKm", 5, "windMs", 8.9, "rainProb", 0))).as(id).doesNotContain("windbreaker");
        }
        assertThat(ids(Map.of("courseId", "dulle-1", "distanceKm", 5, "windMs", 12, "rainProb", 0))).doesNotContain("windbreaker");
    }

    @Test
    void 강수확률_60부터_방수_겉옷이고_바람막이와_겹치지_않는다() {
        assertThat(ids(Map.of("courseId", "olle-15b", "distanceKm", 5, "windMs", 12, "rainProb", 60)))
                .contains("rain-jacket").doesNotContain("windbreaker");
        assertThat(ids(Map.of("courseId", "dulle-1", "distanceKm", 5, "windMs", 0, "rainProb", 59))).doesNotContain("rain-jacket");
    }

    @Test
    void 거리_10km부터_리커버리_스테이션_방문은_짐_보관() {
        assertThat(ids(Map.of("courseId", "olle-15b", "distanceKm", 10, "visitStation", true))).contains("recovery", "storage");
        assertThat(ids(Map.of("courseId", "olle-15b", "distanceKm", 9.9))).doesNotContain("recovery", "storage");
    }

    @Test
    void 이유는_도구_값으로_한_줄() {
        assertThat(items(Map.of("courseId", "olle-15b", "distanceKm", 5, "windMs", 9.0, "rainProb", 10)))
                .contains(Map.of("gearId", "windbreaker", "reason", "바람 9m/s · 해안 코스 → 겉옷 추천"));
    }

    @Test
    void 예보가_없으면_겉옷을_판단하지_못했다고_밝힌다() {
        assertThat(suggest(Map.of("courseId", "olle-15b", "distanceKm", 5))).containsKey("note");
        assertThat(suggest(Map.of("courseId", "olle-15b", "distanceKm", 5, "windMs", 3, "rainProb", 10))).doesNotContainKey("note");
    }

    @Test
    void 장비_목록에_없는_품목은_빠진다() {
        RpmDataRepository onlyShoes = new RpmDataRepository(null) {
            @Override public List<GearItem> gearCatalog() {
                return List.of(new GearItem("shoes-road", "SHOES", "로드 러닝화", null));
            }
        };
        var out = new SuggestGearTool(courses, onlyShoes, ScoreProperties.defaults())
                .execute(Map.of("courseId", "olle-15b", "distanceKm", 12, "rainProb", 80));
        assertThat(out.toString()).contains("shoes-road").doesNotContain("rain-jacket", "recovery");
    }

    @Test
    void 없는_코스면_오류_거리가_0이거나_매우_길어도_신발은_하나() {   // #19
        assertThatThrownBy(() -> suggest(Map.of("courseId", "olle-99", "distanceKm", 5))).hasMessageContaining("olle-99");
        assertThat(ids(Map.of("courseId", "olle-15b", "distanceKm", 0))).containsExactly("shoes-road");
        assertThat(ids(Map.of("courseId", "olle-15b", "distanceKm", 1000))).containsExactly("shoes-road", "recovery");
    }
}
