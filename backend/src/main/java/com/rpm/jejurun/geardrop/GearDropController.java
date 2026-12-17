package com.rpm.jejurun.geardrop;

import com.rpm.jejurun.config.RateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;

@RestController
@RequestMapping("/api/gear-drops")
public class GearDropController {

    static final int MAX_SUBMITS = 5;

    private final GearDropService service;
    private final RateLimiter limiter = new RateLimiter(MAX_SUBMITS, Duration.ofMinutes(10));

    public GearDropController(GearDropService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public GearDropService.Submitted submit(@Valid @RequestBody GearDropRequest request, HttpServletRequest http) {
        if (!limiter.tryAcquire(http.getRemoteAddr())) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "신청을 너무 자주 보냈어요");
        }
        return service.submit(request);
    }
}
