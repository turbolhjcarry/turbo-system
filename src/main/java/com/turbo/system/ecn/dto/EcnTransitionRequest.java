package com.turbo.system.ecn.dto;

import com.turbo.system.ecn.entity.EcnEvent;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record EcnTransitionRequest(
        @NotNull EcnEvent event,
        @Size(max = 500) String remark,
        Long assigneeId) {
}
