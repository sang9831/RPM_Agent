package com.rpm.jejurun.geardrop.controller;

import com.rpm.jejurun.geardrop.service.GearDropService;
import com.rpm.jejurun.config.properties.AppProperties;
import com.rpm.jejurun.config.DbConfig;
import com.rpm.jejurun.config.util.RateLimiter;
import com.rpm.jejurun.course.repository.CourseRepository;
import com.rpm.jejurun.rpm.RpmDataRepository;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 기어 드롭 신청 저장과 반복 신청 제한 (#34) */
class GearDropControllerTest {

    private static final AppProperties PROPS = new AppProperties(null, "../data", null, 7.0, null, null);
    private static final String BODY = """
            {"courseId": "olle-14", "items": [{"gearId": "shoes-road", "size": null}],
             "deliveryPlace": "협재해수욕장", "deliveryAt": "2026-12-18T08:00",
             "pickupPlace": "협재해수욕장", "pickupAt": "2026-12-18T09:30",
             "name": "테스트", "phone": "010-0000-0000", "consent": true}""";

    private RpmDataRepository rpm;
    private CourseRepository courses;

    @BeforeEach
    void setUp() throws Exception {
        rpm = new RpmDataRepository(PROPS);
        rpm.load();
        courses = new CourseRepository(PROPS);
        courses.load();
        // 로그인 확인은 AdminTest에서. 여기서는 로그인한 사용자 한 명으로 둠 (#122)
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(
                Jwt.withTokenValue("t").header("alg", "ES256").subject("11111111-1111-1111-1111-111111111111").build()));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private MockMvc mvc(JdbcClient db) {
        return MockMvcBuilders.standaloneSetup(new GearDropController(new GearDropService(rpm, courses, db)))
                .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver()).build();
    }

    private static int submit(MockMvc mvc, String body, String ip) throws Exception {
        return mvc.perform(post("/api/gear-drops").contentType(MediaType.APPLICATION_JSON).content(body)
                .with(r -> { r.setRemoteAddr(ip); return r; })).andReturn().getResponse().getStatus();
    }

    @Test
    void 잘못된_신청은_400() throws Exception {
        MockMvc mvc = mvc(null);
        assertThat(submit(mvc, BODY, "1")).isEqualTo(201);
        assertThat(submit(mvc, BODY.replace("olle-14", "olle-99"), "2")).as("코스").isEqualTo(400);
        assertThat(submit(mvc, BODY.replace("shoes-road", "rocket"), "2")).as("장비").isEqualTo(400);
        assertThat(submit(mvc, BODY.replace("true", "false"), "2")).as("동의 안 함").isEqualTo(400);
        assertThat(submit(mvc, BODY.replace("테스트", "가".repeat(51)), "2")).as("긴 이름").isEqualTo(400);
    }

    @Test
    void 같은_IP에서_10분에_5번을_넘으면_429() throws Exception {
        MockMvc mvc = mvc(null);
        for (int i = 0; i < GearDropController.MAX_SUBMITS; i++) assertThat(submit(mvc, BODY, "1")).isEqualTo(201);
        assertThat(submit(mvc, BODY, "1")).isEqualTo(429);
        assertThat(submit(mvc, BODY, "2")).as("다른 IP").isEqualTo(201);
    }

    @Test
    void 시간이_지나면_다시_신청할_수_있다() {
        Clock clock = mock(Clock.class);
        Instant t = Instant.parse("2026-12-18T00:00:00Z");
        when(clock.instant()).thenReturn(t);
        RateLimiter limiter = new RateLimiter(2, Duration.ofMinutes(10), clock);
        for (int i = 0; i < 2; i++) assertThat(limiter.tryAcquire("1")).isTrue();
        assertThat(limiter.tryAcquire("1")).isFalse();
        when(clock.instant()).thenReturn(t.plus(Duration.ofMinutes(10)));
        assertThat(limiter.tryAcquire("1")).isTrue();
    }

    @Test
    void DB에_저장하지_못하면_완료로_보이지_않는다() throws Exception {
        try (HikariDataSource ds = new DbConfig().dataSource("jdbc:postgresql://localhost:1/none", "u", "p")) {
            ds.setConnectionTimeout(300);
            assertThat(submit(mvc(JdbcClient.create(ds)), BODY, "1")).isEqualTo(503);
        }
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "TEST_DB_URL", matches = ".+")
    void 신청을_DB에_저장한다() throws Exception {
        try (HikariDataSource ds = new DbConfig().dataSource(System.getenv("TEST_DB_URL"), "postgres", "test")) {
            JdbcClient db = JdbcClient.create(ds);
            db.sql(Files.readString(Path.of("../db/schema.sql"))).update();
            db.sql("insert into courses values ('olle-14', 0, '{}', 'SRID=4326;LINESTRING(126 33, 127 33)'::geography) on conflict do nothing").update();
            db.sql("delete from gear_drop_requests").update();

            mvc(db).perform(post("/api/gear-drops").contentType(MediaType.APPLICATION_JSON).content(BODY))
                    .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("REQUESTED"));

            var row = db.sql("select * from gear_drop_requests").query().singleRow();
            assertThat(row).containsEntry("course_id", "olle-14").containsEntry("name", "테스트")
                    .containsEntry("phone", "010-0000-0000").containsEntry("consent", true).containsEntry("status", "REQUESTED");
            assertThat(row.get("items")).asString().contains("shoes-road");
            assertThat(((java.sql.Timestamp) row.get("delivery_at")).toInstant()).as("한국 시각 8시")
                    .isEqualTo(Instant.parse("2026-12-17T23:00:00Z"));
            db.sql("delete from gear_drop_requests").update();
        }
    }
}
