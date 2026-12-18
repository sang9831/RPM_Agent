package com.rpm.jejurun.auth.controller;

import com.rpm.jejurun.auth.config.SecurityConfig;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** 로그인한 사용자 정보 (#122). 화면이 관리자 메뉴를 보일지 정할 때 씀 */
@RestController
public class MeController {

    public record Me(String id, String email, boolean admin) {}

    @GetMapping("/api/me")
    public Me me(@AuthenticationPrincipal Jwt jwt, JwtAuthenticationToken auth) {
        boolean admin = auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_" + SecurityConfig.ADMIN));
        return new Me(jwt.getSubject(), jwt.getClaimAsString("email"), admin);
    }
}
