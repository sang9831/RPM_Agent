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

import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/** 관리자 로그인과 신청 관리 (#93). 실제 HTTP로 쿠키와 CSRF 토큰까지 확인합니다. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AdminTest {

    /** hash_password.py로 만든 "test-password-1" */
    private static final String HASH = "JGFyZ29uMmlkJHY9MTkkbT0xOTQ1Nix0PTIscD0xJGk5b1FoQ0ZGRFlPQTFFZ3l1Z0RGc3ckTjJxbU4vUmc3cGk0WmpyamlwZE9Sa0t1UjRzelMwd1N2b2IzZVZnSmZKYw==";

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("app.agent.provider", () -> "anthropic");
        registry.add("app.admin.username", () -> "rpm");
        registry.add("app.admin.password-hash", () -> HASH);
        registry.add("app.db.url", () -> Optional.ofNullable(System.getenv("TEST_DB_URL")).orElse(""));
        registry.add("app.db.user", () -> "postgres");
        registry.add("app.db.password", () -> "test");
    }

    @MockitoBean
    AnthropicClient anthropicClient;

    @LocalServerPort
    int port;

    @Autowired
    ObjectProvider<JdbcClient> db;

    /** 쿠키를 기억하는 브라우저 하나. ip마다 로그인 횟수를 따로 셈 */
    private class Browser {
        final CookieManager cookies = new CookieManager();
        final HttpClient http = HttpClient.newBuilder().cookieHandler(cookies).build();
        final String ip;
        boolean csrf = true;

        Browser(String ip) {
            this.ip = ip;
        }

        HttpResponse<String> get(String path) throws Exception {
            return http.send(request(path).build(), HttpResponse.BodyHandlers.ofString());
        }

        HttpResponse<String> post(String path, String type, String body) throws Exception {
            HttpRequest.Builder r = request(path).header("Content-Type", type).POST(HttpRequest.BodyPublishers.ofString(body));
            if (csrf) cookies.getCookieStore().getCookies().stream().filter(c -> c.getName().equals("XSRF-TOKEN"))
                    .forEach(c -> r.header("X-XSRF-TOKEN", c.getValue()));
            return http.send(r.build(), HttpResponse.BodyHandlers.ofString());
        }

        int login(String password) throws Exception {
            get("/api/admin/gear-drops");   // 화면도 먼저 목록을 불러 보고 401이면 로그인 폼을 보여 줌 (이때 CSRF 쿠키를 받음)
            return post("/api/admin/login", "application/x-www-form-urlencoded", "username=rpm&password=" + password).statusCode();
        }

        private HttpRequest.Builder request(String path) {
            return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).header("X-Forwarded-For", ip);
        }
    }

    @Test
    void 로그인하지_않으면_볼_수_없고_러너_API는_그대로_열려_있다() throws Exception {
        Browser b = new Browser("203.0.113.1");
        assertThat(b.get("/api/admin/gear-drops").statusCode()).isEqualTo(401);
        assertThat(b.post("/api/admin/gear-drops/delete", "application/json", "{\"ids\":[]}").statusCode()).isEqualTo(401);
        assertThat(b.get("/api/courses").statusCode()).isEqualTo(200);
        b.csrf = false;
        assertThat(b.post("/api/gear-drops", "application/json", "{}").statusCode()).as("CSRF 없이도 입력 검사까지 감").isEqualTo(400);
    }

    @Test
    void 비밀번호가_맞아야_로그인되고_로그아웃하면_다시_막힌다() throws Exception {
        Browser b = new Browser("203.0.113.2");
        assertThat(b.login("wrong")).isEqualTo(401);
        assertThat(b.get("/api/admin/gear-drops").statusCode()).isEqualTo(401);
        assertThat(b.login("test-password-1")).isEqualTo(204);
        assertThat(b.get("/api/admin/gear-drops").statusCode()).isNotEqualTo(401);
        assertThat(b.post("/api/admin/logout", "application/json", "").statusCode()).isEqualTo(204);
        assertThat(b.get("/api/admin/gear-drops").statusCode()).isEqualTo(401);
    }

    @Test
    void CSRF_토큰이_없으면_로그인한_상태여도_바꿀_수_없다() throws Exception {
        Browser b = new Browser("203.0.113.3");
        assertThat(b.login("test-password-1")).isEqualTo(204);
        b.get("/api/admin/gear-drops");
        b.csrf = false;
        assertThat(b.post("/api/admin/gear-drops/delete", "application/json", "{\"ids\":[]}").statusCode()).isEqualTo(403);
    }

    @Test
    void 로그인을_계속_틀리면_막힌다() throws Exception {
        Browser b = new Browser("203.0.113.4");
        for (int i = 0; i < AdminSecurityConfig.MAX_LOGINS; i++) assertThat(b.login("wrong")).isEqualTo(401);
        assertThat(b.login("test-password-1")).as("맞는 비밀번호도 잠시 막힘").isEqualTo(429);
        assertThat(new Browser("203.0.113.5").login("test-password-1")).as("다른 IP").isEqualTo(204);
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "TEST_DB_URL", matches = ".+")
    void 신청을_보고_확정하고_지운다() throws Exception {
        JdbcClient sql = db.getObject();
        sql.sql(Files.readString(Path.of("../db/schema.sql"))).update();
        sql.sql("insert into courses values ('olle-14', 0, '{}', 'SRID=4326;LINESTRING(126 33, 127 33)'::geography) on conflict do nothing").update();
        sql.sql("delete from gear_drop_requests").update();
        Browser b = new Browser("203.0.113.6");
        assertThat(b.post("/api/gear-drops", "application/json", """
                {"courseId": "olle-14", "items": [{"gearId": "shoes-road", "size": "250mm"}],
                 "deliveryPlace": "협재해수욕장", "deliveryAt": "2026-12-18T08:00",
                 "pickupPlace": "협재해수욕장", "pickupAt": "2026-12-18T09:30",
                 "name": "테스트", "phone": "010-0000-0000", "consent": true}""").statusCode()).isEqualTo(201);

        assertThat(b.login("test-password-1")).isEqualTo(204);
        assertThat(b.get("/api/admin/gear-drops").body()).contains("올레 14코스", "로드 러닝화 · 250mm", "2026-12-18T08:00", "REQUESTED", "010-0000-0000");
        String id = sql.sql("select id::text from gear_drop_requests").query(String.class).single();

        String path = "/api/admin/gear-drops/" + id + "/status";
        assertThat(b.post(path, "application/json", "{\"status\":\"CONFIRMED\"}").statusCode()).isEqualTo(204);
        assertThat(b.post(path, "application/json", "{\"status\":\"WRONG\"}").statusCode()).isEqualTo(400);
        assertThat(b.post(path.replace(id, "00000000-0000-0000-0000-000000000000"), "application/json", "{\"status\":\"CANCELED\"}").statusCode()).isEqualTo(404);
        assertThat(b.get("/api/admin/gear-drops").body()).contains("CONFIRMED");

        assertThat(b.post("/api/admin/gear-drops/delete", "application/json", "{\"ids\":[\"" + id + "\"]}").statusCode()).isEqualTo(204);
        assertThat(b.get("/api/admin/gear-drops").body()).isEqualTo("[]");
    }
}
