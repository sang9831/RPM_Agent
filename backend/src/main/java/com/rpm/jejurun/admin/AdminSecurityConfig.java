package com.rpm.jejurun.admin;

import com.rpm.jejurun.config.ClientIp;
import com.rpm.jejurun.config.RateLimiter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Duration;
import java.util.Base64;

/**
 * 관리자 로그인 (#93). /api/admin/**에만 적용하고 나머지 API는 그대로 열려 있습니다.
 * 계정은 하나이고 환경변수 ADMIN_USERNAME, ADMIN_PASSWORD_HASH로 정합니다 (backend/scripts/hash_password.py).
 * 둘 중 하나라도 없으면 아무도 로그인할 수 없습니다.
 */
@Configuration
@ConditionalOnWebApplication
public class AdminSecurityConfig {

    static final int MAX_LOGINS = 10;
    private static final String LOGIN = "/api/admin/login";

    @Bean
    public SecurityFilterChain adminSecurity(HttpSecurity http) throws Exception {
        return http.securityMatcher("/api/admin/**")
                .authorizeHttpRequests(a -> a.anyRequest().authenticated())
                // sslip.io는 남의 주소와 같은 사이트로 취급될 수 있어 SameSite 쿠키만 믿지 않고 CSRF 토큰도 확인
                .csrf(c -> c.spa())
                .formLogin(f -> f.loginProcessingUrl(LOGIN).permitAll()
                        .successHandler((req, res, auth) -> res.setStatus(204))
                        .failureHandler((req, res, e) -> res.setStatus(401)))
                .logout(l -> l.logoutUrl("/api/admin/logout")
                        .logoutSuccessHandler((req, res, auth) -> res.setStatus(204)))
                .exceptionHandling(e -> e.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
                .requestCache(c -> c.disable())
                .addFilterBefore(new LoginLimit(), UsernamePasswordAuthenticationFilter.class)
                .build();
    }

    /** Argon2id. 값은 hash_password.py와 같음 (솔트 16, 해시 32바이트, 병렬 1, 메모리 19MiB, 반복 2) */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new Argon2PasswordEncoder(16, 32, 1, 19_456, 2);
    }

    @Bean
    public UserDetailsService admin(@Value("${app.admin.username:}") String username,
                                    @Value("${app.admin.password-hash:}") String hash) {
        if (username.isBlank() || hash.isBlank()) return new InMemoryUserDetailsManager();
        // 해시의 $를 docker compose가 변수로 바꾸지 않도록 .env에는 base64로 감싸 넣음
        String argon2 = new String(Base64.getDecoder().decode(hash));
        return new InMemoryUserDetailsManager(User.withUsername(username).password(argon2).build());
    }

    /** 비밀번호를 계속 넣어 보는 것을 막음: 같은 IP에서 10분에 10번 */
    private static class LoginLimit extends OncePerRequestFilter {
        private final RateLimiter limiter = new RateLimiter(MAX_LOGINS, Duration.ofMinutes(10));

        @Override
        protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
                throws ServletException, IOException {
            if ("POST".equals(req.getMethod()) && LOGIN.equals(req.getRequestURI()) && !limiter.tryAcquire(ClientIp.of(req))) {
                res.setStatus(429);
                return;
            }
            chain.doFilter(req, res);
        }
    }
}
