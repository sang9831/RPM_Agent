package com.rpm.jejurun.health;

import com.rpm.jejurun.config.properties.AppProperties;
import com.rpm.jejurun.course.repository.CourseRepository;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class HealthControllerTest {

    private static AppProperties props(String dataDir) {
        return new AppProperties("http://localhost:3000", dataDir,
                new AppProperties.Agent("test-model", 1000, 15), 6.0,
                new AppProperties.PublicData(""), new AppProperties.Kakao(""));
    }

    @Test
    void 코스를_읽었으면_UP() throws Exception {
        CourseRepository courses = new CourseRepository(props("../data"));
        courses.load();
        var res = new HealthController(courses).health();
        assertThat(res.getStatusCode().value()).isEqualTo(200);
        assertThat(res.getBody()).containsEntry("status", "UP").containsEntry("courses", 38);
    }

    @Test
    void 코스가_없으면_503() {
        var res = new HealthController(new CourseRepository(props("../data"))).health();   // load() 전
        assertThat(res.getStatusCode().value()).isEqualTo(503);
    }
}
