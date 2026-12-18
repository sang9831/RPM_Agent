package com.rpm.jejurun.course.repository;

import com.rpm.jejurun.course.domain.Course;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.lang.reflect.RecordComponent;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * data/courses.json(build_courses.py 결과)의 필드가 Course 레코드에 모두 있는지 확인합니다.
 * 레코드에 없는 필드는 읽을 때 조용히 버려지므로, 변환 스크립트에 필드를 추가하면 여기서 알려 줍니다.
 */
class CourseFieldsTest {

    private static final Path COURSES_JSON = Path.of("..", "data", "courses.json");

    @Test
    void courses_json의_필드가_Course_레코드에_모두_있다() {
        JsonNode courses = new JsonMapper().readTree(COURSES_JSON.toFile()).get("courses");
        assertThat(courses.size()).isEqualTo(38);

        Set<String> course = new TreeSet<>(), tags = new TreeSet<>(), place = new TreeSet<>();
        for (JsonNode c : courses) {
            course.addAll(c.propertyNames());
            tags.addAll(c.get("tags").propertyNames());
            place.addAll(c.get("start").propertyNames());
            place.addAll(c.get("end").propertyNames());
        }

        assertThat(componentNames(Course.class)).containsAll(course);
        assertThat(componentNames(Course.Tags.class)).containsAll(tags);
        assertThat(componentNames(Course.Place.class)).containsAll(place);
    }

    private static Set<String> componentNames(Class<? extends Record> type) {
        return Arrays.stream(type.getRecordComponents()).map(RecordComponent::getName).collect(Collectors.toSet());
    }
}
