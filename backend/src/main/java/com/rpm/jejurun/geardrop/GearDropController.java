package com.rpm.jejurun.geardrop;

import com.rpm.jejurun.config.ClientIp;
import com.rpm.jejurun.config.RateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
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
    static final int MAX_LOOKUPS = 10;

    public record Lookup(@NotBlank @Size(max = 20) String number, @NotBlank @Size(max = 30) String phone) {}

    private final GearDropService service;
    private final RateLimiter limiter = new RateLimiter(MAX_SUBMITS, Duration.ofMinutes(10));
    private final RateLimiter lookupLimiter = new RateLimiter(MAX_LOOKUPS, Duration.ofMinutes(10));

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

    /** 신청번호·연락처로 조회 (#94). 연락처가 주소나 접속 기록에 남지 않게 POST로 받음 */
    @PostMapping("/lookup")
    public GearDropService.Found lookup(@Valid @RequestBody Lookup lookup, HttpServletRequest http) {
        if (!lookupLimiter.tryAcquire(ClientIp.of(http))) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "조회를 너무 자주 했어요");
        }
        return service.find(lookup.number(), lookup.phone());
    }
}
