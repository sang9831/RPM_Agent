package com.rpm.jejurun.geardrop.controller;

import com.rpm.jejurun.geardrop.dto.GearDropRequest;
import com.rpm.jejurun.geardrop.service.GearDropService;
import com.rpm.jejurun.config.util.ClientIp;
import com.rpm.jejurun.config.util.RateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/gear-drops")
public class GearDropController {

    static final int MAX_SUBMITS = 5;

    private final GearDropService service;
    private final RateLimiter limiter = new RateLimiter(MAX_SUBMITS, Duration.ofMinutes(10));

    public GearDropController(GearDropService service) {
        this.service = service;
    }

    /** 로그인한 사람만 (SecurityConfig, #122) */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public GearDropService.Submitted submit(@Valid @RequestBody GearDropRequest request, @AuthenticationPrincipal Jwt jwt,
                                            HttpServletRequest http) {
        if (!limiter.tryAcquire(ClientIp.of(http))) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "신청을 너무 자주 보냈어요");
        }
        return service.submit(request, UUID.fromString(jwt.getSubject()));
    }

    /** 로그인한 사람의 신청 목록 (#122, SecurityConfig에서 로그인 필요) */
    @GetMapping("/mine")
    public List<GearDropService.Mine> mine(@AuthenticationPrincipal Jwt jwt) {
        return service.findMine(UUID.fromString(jwt.getSubject()));
    }
}
