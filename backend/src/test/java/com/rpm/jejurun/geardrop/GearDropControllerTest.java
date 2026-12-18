package com.rpm.jejurun.geardrop;

import com.rpm.jejurun.config.AppProperties;
import com.rpm.jejurun.config.DbConfig;
import com.rpm.jejurun.config.RateLimiter;
import com.rpm.jejurun.course.CourseRepository;
import com.rpm.jejurun.rpm.RpmDataRepository;
import com.jayway.jsonpath.JsonPath;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.nio.charset.StandardCharsets;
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

    private static MockHttpServletResponse lookup(MockMvc mvc, String number, String phone, String ip) throws Exception {
        return mvc.perform(post("/api/gear-drops/lookup").contentType(MediaType.APPLICATION_JSON)
                .content("{\"number\": \"%s\", \"phone\": \"%s\"}".formatted(number, phone))
                .with(r -> { r.setRemoteAddr(ip); return r; })).andReturn().getResponse();
    }

    @Test
    void 조회도_같은_IP에서_10분에_10번을_넘으면_429() throws Exception {
        MockMvc mvc = mvc(null);
        assertThat(lookup(mvc, "", "010-0000-0000", "1").getStatus()).as("빈 신청번호").isEqualTo(400);
        for (int i = 0; i < GearDropController.MAX_LOOKUPS; i++) {
            assertThat(lookup(mvc, "ABCD1234", "010-0000-0000", "1").getStatus()).as("DB 없음").isEqualTo(503);
        }
        assertThat(lookup(mvc, "ABCD1234", "010-0000-0000", "1").getStatus()).isEqualTo(429);
        assertThat(submit(mvc, BODY, "1")).as("신청 횟수와 따로 셈").isEqualTo(201);
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "TEST_DB_URL", matches = ".+")
    void 신청번호와_연락처가_모두_맞아야_조회된다() throws Exception {
        try (HikariDataSource ds = new DbConfig().dataSource(System.getenv("TEST_DB_URL"), "postgres", "test")) {
            JdbcClient db = JdbcClient.create(ds);
            db.sql(Files.readString(Path.of("../db/schema.sql"))).update();
            db.sql("insert into courses values ('olle-14', 0, '{}', 'SRID=4326;LINESTRING(126 33, 127 33)'::geography) on conflict do nothing").update();
            db.sql("delete from gear_drop_requests").update();
            MockMvc mvc = mvc(db);
            String submitted = mvc.perform(post("/api/gear-drops").contentType(MediaType.APPLICATION_JSON).content(BODY))
                    .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
            String number = JsonPath.read(submitted, "$.number");
            assertThat(number).matches("[0-9A-F]{8}");

            MockHttpServletResponse found = lookup(mvc, number, "010-0000-0000", "1");
            assertThat(found.getStatus()).isEqualTo(200);
            assertThat(found.getContentAsString(StandardCharsets.UTF_8)).contains("REQUESTED", "올레 14코스", "협재해수욕장")
                    .as("이름과 연락처는 돌려주지 않음").doesNotContain("테스트", "010-0000-0000");
            String typed = number.substring(0, 4).toLowerCase() + "-" + number.substring(4);
            assertThat(lookup(mvc, typed, "010 0000 0000", "1").getStatus()).as("소문자, 하이픈").isEqualTo(200);

            MockHttpServletResponse wrongPhone = lookup(mvc, number, "010-0000-0001", "1");
            MockHttpServletResponse wrongNumber = lookup(mvc, "ZZZZZZZZ", "010-0000-0000", "1");
            assertThat(wrongPhone.getStatus()).isEqualTo(404);
            assertThat(wrongNumber.getStatus()).isEqualTo(404);
            assertThat(wrongPhone.getErrorMessage()).as("무엇이 틀렸는지 구분되지 않음").isEqualTo(wrongNumber.getErrorMessage());

            db.sql("update gear_drop_requests set phone = 'abc'").update();
            assertThat(lookup(mvc, number, "xyz", "1").getStatus()).as("숫자 없는 연락처").isEqualTo(404);
            db.sql("delete from gear_drop_requests").update();
        }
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
