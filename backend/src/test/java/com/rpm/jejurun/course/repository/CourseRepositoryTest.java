package com.rpm.jejurun.course.repository;

import com.rpm.jejurun.course.domain.Course;
import com.rpm.jejurun.config.properties.AppProperties;
import com.rpm.jejurun.support.TestData;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class CourseRepositoryTest {

    private CourseRepository repo;

    @BeforeEach
    void setUp() throws Exception {
        repo = new CourseRepository(TestData.props());
        repo.load();
    }

    @Test
    void courses_json이_없으면_샘플_3개를_읽는다() {
        assertThat(repo.findAll()).extracting(Course::id)
                .containsExactly("olle-14", "olle-15b", "dulle-1");
    }

    @Test
    void 등록된_코스만_exists가_true() {
        assertThat(repo.exists("olle-14")).isTrue();
        assertThat(repo.exists("dulle-1")).isTrue();
        assertThat(repo.exists("olle-99")).isFalse();
        assertThat(repo.exists("")).isFalse();
    }

    @Test
    void id로_코스를_찾는다() {
        Course c = repo.findById("olle-15b").orElseThrow();
        assertThat(c.name()).isEqualTo("올레 15-B코스");
        assertThat(c.type()).isEqualTo("SEA");
        assertThat(c.region()).isEqualTo("JEJU_WEST");
        assertThat(c.tags().climb()).isEqualTo("LOW");
        assertThat(c.route()).hasSize(4);
        assertThat(repo.findById("olle-99")).isEmpty();
    }

    @Test
    void 샘플에_없는_선택_필드는_비어_있다() {
        Course c = repo.findById("olle-14").orElseThrow();
        assertThat(c.notice()).isNull();
        assertThat(c.routeIncomplete()).isNull();
    }

    @Test
    void courses_json이_있으면_샘플보다_먼저_읽는다(@TempDir Path dir) throws Exception {
        Files.copy(TestData.dataDir().resolve("courses.sample.json"), dir.resolve("courses.sample.json"));
        Files.writeString(dir.resolve("courses.json"), """
                {"courses": [{
                  "id": "olle-7", "name": "올레 7코스", "category": "OLLE", "type": "SEA", "region": "SEOGWIPO_WEST",
                  "lengthKm": 12.9, "walkMinutes": 210,
                  "start": {"name": "서귀포올레여행자센터", "lat": 33.2465, "lng": 126.5617},
                  "end": {"name": "서귀포버스터미널", "lat": 33.2491, "lng": 126.5083},
                  "waypoints": [], "tags": {"climb": "LOW", "coast": null, "seasons": [], "surface": "PAVED",
                           "carTraffic": true, "lateAfternoonCaution": false, "sights": []},
                  "route": [[33.2465, 126.5617], [33.2308, 126.5066]],
                  "routeIncomplete": true, "notice": "임시 우회 중"
                }]}
                """);
        AppProperties p = TestData.props();
        CourseRepository custom = new CourseRepository(new AppProperties(p.frontendOrigin(), dir.toString(),
                p.agent(), p.defaultPaceMinPerKm(), p.publicData(), p.kakao()));
        custom.load();

        assertThat(custom.findAll()).extracting(Course::id).containsExactly("olle-7");
        Course c = custom.findById("olle-7").orElseThrow();
        assertThat(c.routeIncomplete()).isTrue();
        assertThat(c.notice()).isEqualTo("임시 우회 중");
    }
}
