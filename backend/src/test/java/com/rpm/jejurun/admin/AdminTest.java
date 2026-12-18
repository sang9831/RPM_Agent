package com.rpm.jejurun.admin;

import com.anthropic.client.AnthropicClient;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import com.rpm.jejurun.auth.UserRoles;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * 로그인 확인과 관리자 신청 관리 (#93, #122). 실제 HTTP로 Authorization 헤더까지 확인합니다.
 * Supabase 토큰 확인(JwtDecoder)과 역할 조회(UserRoles)는 가짜로 바꿔 둡니다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AdminTest {

    private static final String USER_ID = "11111111-1111-1111-1111-111111111111";
    private static final String ADMIN_ID = "22222222-2222-2222-2222-222222222222";
    private static final String BODY = """
            {"courseId": "olle-14", "items": [{"gearId": "shoes-road", "size": "250mm"}],
             "deliveryPlace": "협재해수욕장", "deliveryAt": "2026-12-18T08:00",
             "pickupPlace": "협재해수욕장", "pickupAt": "2026-12-18T09:30",
             "name": "테스트", "phone": "010-0000-0000", "consent": true}""";

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("app.agent.provider", () -> "anthropic");
        registry.add("app.db.url", () -> Optional.ofNullable(System.getenv("TEST_DB_URL")).orElse(""));
        registry.add("app.db.user", () -> "postgres");
        registry.add("app.db.password", () -> "test");
    }

    @MockitoBean
    AnthropicClient anthropicClient;

    @MockitoBean
    JwtDecoder jwtDecoder;

    @MockitoBean
    UserRoles roles;

    @LocalServerPort
    int port;

    @Autowired
    ObjectProvider<JdbcClient> db;

    @BeforeEach
    void tokens() {
        when(jwtDecoder.decode(anyString())).thenAnswer(call -> switch (call.<String>getArgument(0)) {
            case "user-token" -> jwt(USER_ID, "user@test.kr");
            case "admin-token" -> jwt(ADMIN_ID, "admin@test.kr");
            default -> throw new BadJwtException("잘못된 토큰");
        });
        when(roles.isAdmin(ADMIN_ID)).thenReturn(true);
    }

    private static Jwt jwt(String sub, String email) {
        return Jwt.withTokenValue("t").header("alg", "ES256").subject(sub).claim("email", email).build();
    }

    private final HttpClient http = HttpClient.newHttpClient();

    private HttpResponse<String> get(String path, String token) throws Exception {
        return http.send(request(path, token).build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> post(String path, String token, String body) throws Exception {
        return http.send(request(path, token).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpRequest.Builder request(String path, String token) {
        HttpRequest.Builder r = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
        return token == null ? r : r.header("Authorization", "Bearer " + token);
    }

    @Test
    void 로그인하지_않으면_신청과_관리자는_막히고_나머지는_열려_있다() throws Exception {
        assertThat(get("/api/admin/gear-drops", null).statusCode()).isEqualTo(401);
        assertThat(post("/api/admin/gear-drops/delete", null, "{\"ids\":[]}").statusCode()).isEqualTo(401);
        assertThat(get("/api/me", null).statusCode()).isEqualTo(401);
        assertThat(post("/api/gear-drops", null, "{}").statusCode()).as("기어 드롭 신청").isEqualTo(401);
        assertThat(get("/api/gear-drops/mine", null).statusCode()).as("내 신청 목록").isEqualTo(401);
        assertThat(get("/api/courses", null).statusCode()).isEqualTo(200);
        assertThat(post("/api/gear-drops/lookup", null, "{}").statusCode()).as("신청 조회는 그대로").isEqualTo(400);
        assertThat(get("/api/me", "fake-token").statusCode()).as("잘못된 토큰").isEqualTo(401);
    }

    @Test
    void 일반_사용자는_신청할_수_있지만_관리자_API는_403() throws Exception {
        assertThat(get("/api/me", "user-token").body()).contains(USER_ID, "user@test.kr", "\"admin\":false");
        assertThat(post("/api/gear-drops", "user-token", "{}").statusCode()).as("입력 검사까지 감").isEqualTo(400);
        assertThat(get("/api/gear-drops/mine", "user-token").statusCode()).as("내 신청 목록").isNotIn(401, 403);
        assertThat(get("/api/admin/gear-drops", "user-token").statusCode()).isEqualTo(403);
        assertThat(post("/api/admin/gear-drops/delete", "user-token", "{\"ids\":[]}").statusCode()).isEqualTo(403);
    }

    @Test
    void 관리자_역할이면_관리자_API에_들어간다() throws Exception {
        assertThat(get("/api/me", "admin-token").body()).contains("\"admin\":true");
        assertThat(get("/api/admin/gear-drops", "admin-token").statusCode()).isNotIn(401, 403);
    }

    @Test
    void 다른_주소의_화면이_토큰을_붙여_신청할_수_있다() throws Exception {
        HttpResponse<String> preflight = http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/gear-drops"))
                .method("OPTIONS", HttpRequest.BodyPublishers.noBody())
                .header("Origin", "http://localhost:3000")
                .header("Access-Control-Request-Method", "POST")
                .header("Access-Control-Request-Headers", "authorization,content-type").build(), HttpResponse.BodyHandlers.ofString());
        assertThat(preflight.statusCode()).isEqualTo(200);
        assertThat(preflight.headers().firstValue("Access-Control-Allow-Headers").orElse("")).containsIgnoringCase("authorization");
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "TEST_DB_URL", matches = ".+")
    void 신청을_보고_확정하고_지운다() throws Exception {
        JdbcClient sql = db.getObject();
        sql.sql(Files.readString(Path.of("../db/schema.sql"))).update();
        sql.sql("insert into courses values ('olle-14', 0, '{}', 'SRID=4326;LINESTRING(126 33, 127 33)'::geography) on conflict do nothing").update();
        sql.sql("delete from gear_drop_requests").update();
        assertThat(post("/api/gear-drops", "user-token", BODY).statusCode()).isEqualTo(201);
        assertThat(sql.sql("select user_id::text from gear_drop_requests").query(String.class).single()).as("신청한 사람").isEqualTo(USER_ID);
        assertThat(get("/api/gear-drops/mine", "user-token").body()).as("내 신청 목록").contains("올레 14코스", "REQUESTED")
                .doesNotContain("테스트", "010-0000-0000");
        assertThat(get("/api/gear-drops/mine", "admin-token").body()).as("다른 사람의 신청은 안 보임").isEqualTo("[]");

        assertThat(get("/api/admin/gear-drops", "admin-token").body()).contains("올레 14코스", "로드 러닝화 · 250mm", "2026-12-18T08:00", "REQUESTED", "010-0000-0000");
        String id = sql.sql("select id::text from gear_drop_requests").query(String.class).single();

        String path = "/api/admin/gear-drops/" + id + "/status";
        assertThat(post(path, "admin-token", "{\"status\":\"CONFIRMED\"}").statusCode()).isEqualTo(204);
        assertThat(post(path, "admin-token", "{\"status\":\"WRONG\"}").statusCode()).isEqualTo(400);
        assertThat(post(path.replace(id, "00000000-0000-0000-0000-000000000000"), "admin-token", "{\"status\":\"CANCELED\"}").statusCode()).isEqualTo(404);
        assertThat(get("/api/admin/gear-drops", "admin-token").body()).contains("CONFIRMED");

        assertThat(post("/api/admin/gear-drops/delete", "admin-token", "{\"ids\":[\"" + id + "\"]}").statusCode()).isEqualTo(204);
        assertThat(get("/api/admin/gear-drops", "admin-token").body()).isEqualTo("[]");
    }
}
