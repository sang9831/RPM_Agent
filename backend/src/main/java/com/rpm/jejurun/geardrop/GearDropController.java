package com.rpm.jejurun.geardrop;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/gear-drops")
public class GearDropController {

    private final GearDropService service;
    private final SubmitLimiter limiter;

    public GearDropController(GearDropService service, SubmitLimiter limiter) {
        this.service = service;
        this.limiter = limiter;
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
