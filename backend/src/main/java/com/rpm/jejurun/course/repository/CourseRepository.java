package com.rpm.jejurun.course.repository;

import com.rpm.jejurun.course.domain.Course;
import com.rpm.jejurun.course.util.GeoUtils;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;
import com.rpm.jejurun.config.properties.AppProperties;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.core.JacksonException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * 코스 저장소. 시작할 때 DB의 courses 테이블을 메모리에 올립니다 (#33). 코스는 업로드할 때만 바뀌어서 요청마다 읽지 않습니다.
 * DB 설정이 없거나 읽지 못하면 data/courses.json(없으면 courses.sample.json)을 씁니다.
 */
@Repository
public class CourseRepository {

    private static final Logger log = LoggerFactory.getLogger(CourseRepository.class);

    private final AppProperties props;
    private final JdbcClient db;        // DB 설정이 없으면 null
    private boolean fromDb;             // 코스를 DB에서 읽었는지. 파일로 읽었으면 거리도 DB에 묻지 않음
    private final JsonMapper mapper = JsonMapper.builder()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();
    private final Map<String, Course> courses = new LinkedHashMap<>();

    @Autowired
    public CourseRepository(AppProperties props, ObjectProvider<JdbcClient> db) {
        this(props, db.getIfAvailable());
    }

    /** DB 없이 파일만 (테스트용) */
    public CourseRepository(AppProperties props) {
        this(props, (JdbcClient) null);
    }

    /** 테스트가 DB를 직접 넘길 때 */
    public CourseRepository(AppProperties props, JdbcClient db) {
        this.props = props;
        this.db = db;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record CourseFile(List<Course> courses) {}

    @PostConstruct
    public void load() throws IOException {
        if (db != null && loadFromDb()) return;
        Path dir = Path.of(props.dataDir());
        Path file = Files.exists(dir.resolve("courses.json"))
                ? dir.resolve("courses.json")
                : dir.resolve("courses.sample.json");
        CourseFile data = mapper.readValue(file.toFile(), CourseFile.class);
        data.courses().forEach(c -> courses.put(c.id(), c));
    }

    private boolean loadFromDb() {
        try {
            List<Course> rows = db.sql("select data::text from courses order by position")
                    .query(String.class).list().stream().map(json -> mapper.readValue(json, Course.class)).toList();
            if (rows.isEmpty()) {
                log.warn("DB에 코스가 없어 파일로 읽습니다 (업로드: --app.upload-db=true)");
                return false;
            }
            rows.forEach(c -> courses.put(c.id(), c));
            fromDb = true;
            log.info("DB에서 코스 {}개를 읽었습니다", rows.size());
            return true;
        } catch (DataAccessException | JacksonException e) {
            log.warn("DB에서 코스를 읽지 못해 파일로 읽습니다: {}", e.getMessage());
            return false;
        }
    }

    /** 코스마다 경로에서 가장 가까운 곳까지의 직선거리 km. DB를 쓰면 PostGIS ST_Distance, 아니면 GeoUtils */
    public Map<String, Double> distancesKm(double lat, double lng) {
        if (fromDb) {
            try {
                Map<String, Double> out = new HashMap<>();
                db.sql("select id, st_distance(route, st_point(:lng, :lat)::geography) / 1000 as km from courses")
                        .param("lng", lng).param("lat", lat)
                        .query(rs -> { out.put(rs.getString("id"), rs.getDouble("km")); });
                return out;
            } catch (DataAccessException e) {
                log.warn("DB에서 거리를 계산하지 못해 서버에서 계산합니다: {}", e.getMessage());
            }
        }
        Map<String, Double> out = new HashMap<>();
        courses.forEach((id, c) -> out.put(id, GeoUtils.nearestKm(c.route(), lat, lng)));
        return out;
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
