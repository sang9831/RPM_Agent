package com.rpm.jejurun.course.service;

import com.rpm.jejurun.config.properties.AppProperties;
import com.rpm.jejurun.rpm.RpmDataRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import javax.sql.DataSource;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * db/schema.sql을 적용하고 courses.json과 스테이션 예시 데이터를 DB에 올립니다 (#33).
 * courses.json을 다시 만들 때마다 실행하고, 떠 있는 서버는 다시 시작해야 새 데이터를 읽습니다.
 *
 * <pre>
 * cd backend
 * gradlew.bat bootRun --args="--app.upload-db=true"
 * </pre>
 *
 * 한 트랜잭션이라 중간에 실패하면 아무것도 바뀌지 않습니다. 파일에 없는 코스는 DB에서 지웁니다.
 */
@Component
@ConditionalOnProperty(name = "app.upload-db", havingValue = "true")
public class CourseDbUploader implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(CourseDbUploader.class);

    private final JdbcClient db;
    private final TransactionTemplate tx;
    private final AppProperties props;
    private final RpmDataRepository rpm;
    private final ConfigurableApplicationContext context;

    public CourseDbUploader(JdbcClient db, DataSource dataSource, AppProperties props, RpmDataRepository rpm,
                            ConfigurableApplicationContext context) {
        this.db = db;
        this.tx = new TransactionTemplate(new JdbcTransactionManager(dataSource));
        this.props = props;
        this.rpm = rpm;
        this.context = context;
    }

    @Override
    public void run(ApplicationArguments args) throws IOException {
        int count = upload();
        log.info("DB 업로드 끝: 코스 {}개, 스테이션 {}개", count, rpm.stations().size());
        System.exit(SpringApplication.exit(context, () -> 0));
    }

    int upload() throws IOException {
        Path dir = Path.of(props.dataDir());
        String schema = Files.readString(dir.resolve("../db/schema.sql"));
        JsonNode courses = JsonMapper.builder().build().readTree(dir.resolve("courses.json").toFile()).get("courses");
        tx.executeWithoutResult(status -> {
            db.sql(schema).update();
            List<String> ids = new ArrayList<>();
            for (JsonNode c : courses) {
                String id = c.get("id").asString();
                db.sql("""
                        insert into courses (id, position, data, route)
                        values (:id, :position, :data::jsonb, :route::geography)
                        on conflict (id) do update
                        set position = excluded.position, data = excluded.data, route = excluded.route""")
                        .param("id", id).param("position", ids.size()).param("data", c.toString())
                        .param("route", lineString(c.get("route"))).update();
                ids.add(id);
            }
            db.sql("delete from courses where id not in (:ids)").param("ids", ids).update();
            for (RpmDataRepository.Station s : rpm.stations()) {
                db.sql("""
                        insert into rpm_stations (id, name, address, location, services)
                        values (:id, :name, :address, :location::geography, :services)
                        on conflict (id) do update
                        set name = excluded.name, address = excluded.address, location = excluded.location,
                            services = excluded.services""")
                        .param("id", s.id()).param("name", s.name()).param("address", s.address())
                        .param("location", "SRID=4326;POINT(" + s.lng() + " " + s.lat() + ")")
                        .param("services", s.services().toArray(String[]::new)).update();
            }
        });
        return courses.size();
    }

    /** [[위도, 경도], …] → PostGIS 글자 형식 (경도가 먼저) */
    private static String lineString(JsonNode route) {
        return route.valueStream().map(p -> p.get(1).asDouble() + " " + p.get(0).asDouble())
                .collect(Collectors.joining(",", "SRID=4326;LINESTRING(", ")"));
    }
}
