package com.rpm.jejurun.course.service;

import com.rpm.jejurun.course.repository.CourseRepository;
import com.rpm.jejurun.course.service.CourseDbUploader;
import com.rpm.jejurun.config.properties.AppProperties;
import com.rpm.jejurun.config.DbConfig;
import com.rpm.jejurun.rpm.RpmDataRepository;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.jdbc.core.simple.JdbcClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** DB에서 코스 읽기와 거리 계산 (#33). 실제 DB가 필요한 테스트는 CI의 PostGIS에서만 돕니다 (TEST_DB_URL). */
class CourseDbTest {

    private static final AppProperties PROPS = new AppProperties(null, "../data", null, 7.0, null, null);

    @Test
    void 접속_정보가_없으면_DB를_만들지_않는다() {
        new ApplicationContextRunner().withUserConfiguration(DbConfig.class).withPropertyValues("app.db.url=")
                .run(c -> assertThat(c).hasNotFailed().doesNotHaveBean(JdbcClient.class));
    }

    @Test
    void DB에_연결되지_않아도_파일로_뜬다() throws Exception {
        try (HikariDataSource ds = new DbConfig().dataSource("jdbc:postgresql://localhost:1/none", "u", "p")) {
            ds.setConnectionTimeout(300);
            CourseRepository repo = new CourseRepository(PROPS, JdbcClient.create(ds));
            repo.load();
            assertThat(repo.findAll()).hasSize(38);
            assertThat(repo.distancesKm(33.394, 126.239).get("olle-14")).isLessThan(0.5);
        }
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "TEST_DB_URL", matches = ".+")
    void 올린_코스를_그대로_읽고_거리도_서버_계산과_같다() throws Exception {
        try (HikariDataSource ds = new DbConfig().dataSource(System.getenv("TEST_DB_URL"), "postgres", "test")) {
            JdbcClient db = JdbcClient.create(ds);
            RpmDataRepository rpm = new RpmDataRepository(PROPS);
            rpm.load();
            CourseDbUploader uploader = new CourseDbUploader(db, ds, PROPS, rpm, null);
            uploader.upload();
            // 파일에서 빠진 코스는 다시 올릴 때 지워짐
            db.sql("insert into courses select 'old', 99, data, route from courses limit 1").update();
            assertThat(uploader.upload()).isEqualTo(38);

            CourseRepository file = new CourseRepository(PROPS), fromDb = new CourseRepository(PROPS, db);
            file.load();
            fromDb.load();
            assertThat(fromDb.findAll()).usingRecursiveComparison().isEqualTo(file.findAll());

            for (double[] p : new double[][]{{33.394, 126.239}, {33.4996, 126.5312}, {33.2541, 126.5601}}) {
                var expected = file.distancesKm(p[0], p[1]);
                var actual = fromDb.distancesKm(p[0], p[1]);
                assertThat(actual).containsOnlyKeys(expected.keySet());
                // 구면(haversine)과 타원체(PostGIS) 차이는 0.5% 안
                expected.forEach((id, km) -> assertThat(actual.get(id)).as(id).isCloseTo(km, within(0.005 * km + 0.005)));
            }
            assertThat(actualDistanceComesFromDb(db, fromDb)).isTrue();
            assertThat(db.sql("select count(*) from rpm_stations").query(Integer.class).single()).isEqualTo(rpm.stations().size());
            assertThat(db.sql("select count(*) from pg_tables where schemaname = 'public' and rowsecurity and tablename in ('courses', 'rpm_stations', 'gear_drop_requests')")
                    .query(Integer.class).single()).as("공개 API 차단(RLS)").isEqualTo(3);
        }
    }

    /** DB 경로를 바꾸면 거리도 바뀌어야 함 (서버 계산으로 넘어간 게 아닌지) */
    private static boolean actualDistanceComesFromDb(JdbcClient db, CourseRepository repo) {
        double before = repo.distancesKm(33.394, 126.239).get("olle-14");
        db.sql("update courses set route = 'SRID=4326;LINESTRING(127 34, 127.1 34)'::geography where id = 'olle-14'").update();
        return repo.distancesKm(33.394, 126.239).get("olle-14") > before + 50;
    }
}
