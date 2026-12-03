package com.turbo.system.bom.dto;

import java.math.BigDecimal;
import java.util.List;

public record BomTreeNode(
        Long partId,
        String partNumber,
        String name,
        String revision,
        BigDecimal quantity,
        List<BomTreeNode> children) {
}
