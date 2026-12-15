package com.rpm.jejurun.course;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rpm.jejurun.config.AppProperties;
import jakarta.annotation.PostConstruct;
import org.springframework.stereotype.Repository;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * 코스 저장소. 지금은 data/courses.json(없으면 courses.sample.json)을 메모리에 올립니다.
 * TODO: Supabase(PostGIS) courses 테이블로 교체
 */
@Repository
public class CourseRepository {

    /** 확인 전까지 추천에서 제외할 코스 (기획서: 데이터 확인이 필요한 코스) */
    private static final Set<String> EXCLUDED = Set.of("dulle-3");

    private final AppProperties props;
    private final ObjectMapper mapper = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    private final Map<String, Course> courses = new LinkedHashMap<>();

    public CourseRepository(AppProperties props) {
        this.props = props;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record CourseFile(List<Course> courses) {}

    @PostConstruct
    void load() throws IOException {
        Path dir = Path.of(props.dataDir());
        Path file = Files.exists(dir.resolve("courses.json"))
                ? dir.resolve("courses.json")
                : dir.resolve("courses.sample.json");
        CourseFile data = mapper.readValue(file.toFile(), CourseFile.class);
        data.courses().stream()
                .filter(c -> !EXCLUDED.contains(c.id()))
                .forEach(c -> courses.put(c.id(), c));
    }

    public List<Course> findAll() {
        return List.copyOf(courses.values());
    }

    public Optional<Course> findById(String id) {
        return Optional.ofNullable(courses.get(id));
    }

    public boolean exists(String id) {
        return courses.containsKey(id);
    }
}
