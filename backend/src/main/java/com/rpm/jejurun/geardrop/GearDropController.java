package com.rpm.jejurun.geardrop;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/gear-drops")
public class GearDropController {

    private final GearDropService service;

    public GearDropController(GearDropService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public GearDropService.Submitted submit(@Valid @RequestBody GearDropRequest request) {
        return service.submit(request);
    }
}
