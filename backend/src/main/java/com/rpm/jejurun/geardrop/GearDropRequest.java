package com.rpm.jejurun.geardrop;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDateTime;
import java.util.List;

public record GearDropRequest(
        @NotBlank String courseId,
        @NotEmpty List<Item> items,
        @NotBlank String deliveryPlace,
        @NotNull LocalDateTime deliveryAt,
        @NotBlank String pickupPlace,
        @NotNull LocalDateTime pickupAt,
        @NotBlank String name,
        @NotBlank String phone,
        @AssertTrue boolean consent      // 개인정보 수집 동의
) {
    /** size가 null이면 "RPM 현장 확인" */
    public record Item(@NotBlank String gearId, String size) {}
}
