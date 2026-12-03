package com.turbo.system.bom.dto;

import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;

public record BomLineUpdateRequest(
        BigDecimal quantity,
        @Size(max = 16) String unit,
        Integer findNumber,
        @Size(max = 128) String referenceDesignator,
        LocalDate effectiveFrom,
        LocalDate effectiveTo) {
}
