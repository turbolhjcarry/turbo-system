package com.turbo.system.common.security;

import com.turbo.system.identity.entity.Role;

public record UserPrincipal(Long id, String username, Role role) {

    public boolean isAdmin() {
        return role == Role.ADMIN;
    }

    public boolean canWrite() {
        return role == Role.ADMIN || role == Role.ENGINEER;
    }
}
