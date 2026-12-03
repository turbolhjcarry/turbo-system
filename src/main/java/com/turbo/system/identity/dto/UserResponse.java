package com.turbo.system.identity.dto;

import com.turbo.system.identity.entity.Role;
import com.turbo.system.identity.entity.User;
import java.time.Instant;

public record UserResponse(Long id, String username, String email, String displayName, Role role, boolean enabled,
        Instant createdAt) {

    public static UserResponse from(User user) {
        return new UserResponse(user.getId(), user.getUsername(), user.getEmail(), user.getDisplayName(),
                user.getRole(), user.isEnabled(), user.getCreatedAt());
    }
}
