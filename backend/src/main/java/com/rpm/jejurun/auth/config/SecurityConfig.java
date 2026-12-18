package com.rpm.jejurun.auth.config;

import com.rpm.jejurun.auth.service.UserRoles;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * 로그인 (#122). 회원가입·로그인은 브라우저가 Supabase Auth(카카오·구글·이메일)와 직접 하고,
 * 서버는 요청의 Authorization: Bearer 토큰을 Supabase 공개 키(JWKS)로 확인만 합니다.
 * 로그인이 필요한 곳: 기어 드롭 신청, 내 정보(/api/me), 관리자 API(admin 역할만). 나머지 API는 그대로 열려 있습니다.
 */
@Configuration
@ConditionalOnWebApplication
public class SecurityConfig {

    public static final String ADMIN = "ADMIN";

    @Bean
    public SecurityFilterChain apiSecurity(HttpSecurity http, UserRoles roles) throws Exception {
        return http.securityMatcher("/api/admin/**", "/api/me", "/api/gear-drops", "/api/gear-drops/mine")
                .authorizeHttpRequests(a -> a
                        .requestMatchers(HttpMethod.OPTIONS).permitAll()
                        .requestMatchers("/api/admin/**").hasRole(ADMIN)
                        .anyRequest().authenticated())
                // 쿠키가 아니라 헤더의 토큰으로만 인증해서 CSRF 토큰이 필요 없음
                .csrf(c -> c.disable())
                .cors(Customizer.withDefaults())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .oauth2ResourceServer(o -> o
                        .jwt(j -> j.jwtAuthenticationConverter(jwt -> new JwtAuthenticationToken(jwt, authorities(jwt, roles))))
                        .authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
                .exceptionHandling(e -> e.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
                .build();
    }

    /** 로그인한 사람은 모두 USER, profiles.role이 admin이면 ADMIN도 */
    private static Collection<GrantedAuthority> authorities(Jwt jwt, UserRoles roles) {
        List<GrantedAuthority> list = new ArrayList<>(List.of(new SimpleGrantedAuthority("ROLE_USER")));
        if (roles.isAdmin(jwt.getSubject())) list.add(new SimpleGrantedAuthority("ROLE_" + ADMIN));
        return list;
    }

    /** Supabase가 서명한 토큰인지, 이 프로젝트에서 로그인한 사용자용 토큰인지 확인 */
    @Bean
    public JwtDecoder jwtDecoder(@Value("${app.auth.supabase-url:}") String supabaseUrl) {
        if (supabaseUrl.isBlank()) {
            return token -> {
                throw new BadJwtException("SUPABASE_URL이 없어 로그인을 확인할 수 없어요");
            };
        }
        String issuer = supabaseUrl.replaceAll("/+$", "") + "/auth/v1";
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSetUri(issuer + "/.well-known/jwks.json")
                .jwsAlgorithms(algs -> {
                    algs.add(SignatureAlgorithm.ES256);
                    algs.add(SignatureAlgorithm.RS256);
                })
                .build();
        OAuth2TokenValidator<Jwt> audience = new JwtClaimValidator<List<String>>("aud", aud -> aud != null && aud.contains("authenticated"));
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(JwtValidators.createDefaultWithIssuer(issuer), audience));
        return decoder;
    }
}
