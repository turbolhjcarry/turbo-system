package com.turbo.system.bom.dto;

import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;

public record BomLineCreateRequest(
        @NotNull Long childPartId,
        @NotNull BigDecimal quantity,
        String unit,
        Integer findNumber,
        String referenceDesignator,
        LocalDate effectiveFrom,
        LocalDate effectiveTo) {
}
