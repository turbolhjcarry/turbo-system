package com.turbo.system.bom.dto;

import java.math.BigDecimal;

public record WhereUsedRow(
        Long parentPartId,
        String parentPartNumber,
        String parentName,
        BigDecimal quantity,
        int depth) {
}
