package com.turbo.system.part.dto;

import com.turbo.system.part.entity.LifecycleState;
import jakarta.validation.constraints.NotNull;

public record PartTransitionRequest(@NotNull LifecycleState targetState) {
}
