package com.rpm.jejurun.geardrop.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;
import java.util.List;

public record GearDropRequest(
        @NotBlank String courseId,
        @NotEmpty @Size(max = 20) List<@Valid Item> items,
        @NotBlank @Size(max = 200) String deliveryPlace,
        @NotNull LocalDateTime deliveryAt,
        @NotBlank @Size(max = 200) String pickupPlace,
        @NotNull LocalDateTime pickupAt,
        @NotBlank @Size(max = 50) String name,
        @NotBlank @Size(max = 30) String phone,
        @AssertTrue boolean consent      // 개인정보 수집 동의
) {
    /** size가 null이면 "RPM 현장 확인" */
    public record Item(@NotBlank String gearId, @Size(max = 20) String size) {}
}
