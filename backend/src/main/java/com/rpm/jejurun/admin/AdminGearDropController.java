package com.rpm.jejurun.admin;

import com.rpm.jejurun.geardrop.service.GearDropService;
import com.rpm.jejurun.geardrop.service.GearDropService.Saved;
import com.rpm.jejurun.geardrop.service.GearDropService.Status;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/** 관리자용 기어 드롭 신청 관리 (#93). 로그인은 AdminSecurityConfig */
@RestController
@RequestMapping("/api/admin/gear-drops")
public class AdminGearDropController {

    public record StatusChange(@NotNull Status status) {}

    public record Ids(@NotEmpty List<@NotNull UUID> ids) {}

    private final GearDropService service;

    public AdminGearDropController(GearDropService service) {
        this.service = service;
    }

    @GetMapping
    public List<Saved> list() {
        return service.findAll();
    }

    @PostMapping("/{id}/status")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changeStatus(@PathVariable UUID id, @Valid @RequestBody StatusChange change) {
        service.changeStatus(id, change.status());
    }

    /** 화면에 보이는 신청만 지우도록 id를 받음 (그 사이 들어온 신청은 남음) */
    @PostMapping("/delete")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@Valid @RequestBody Ids ids) {
        service.delete(ids.ids());
    }
}
