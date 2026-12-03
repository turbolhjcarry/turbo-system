package com.turbo.system.identity.dto;

import com.turbo.system.identity.entity.Role;
import jakarta.validation.constraints.NotNull;

public record UpdateRoleRequest(@NotNull Role role) {
}
