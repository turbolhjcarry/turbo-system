package com.turbo.system.common.security;

import com.turbo.system.common.error.BusinessException;
import com.turbo.system.common.error.ErrorCode;
import com.turbo.system.identity.entity.Role;
import java.util.Collection;
import java.util.Optional;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;

public final class SecurityUtils {

    private SecurityUtils() {
    }

    public static Optional<UserPrincipal> currentUserOrNull() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) {
            return Optional.empty();
        }
        Object principal = authentication.getPrincipal();
        if (principal instanceof UserPrincipal userPrincipal) {
            return Optional.of(userPrincipal);
        }
        if (principal instanceof UserDetails userDetails) {
            return Optional.of(new UserPrincipal(null, userDetails.getUsername(),
                    resolveRole(authentication.getAuthorities())));
        }
        if (principal instanceof String username && !"anonymousUser".equals(username)) {
            return Optional.of(new UserPrincipal(null, username,
                    resolveRole(authentication.getAuthorities())));
        }
        return Optional.empty();
    }

    public static UserPrincipal currentUser() {
        return currentUserOrNull().orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
    }

    public static String currentUsernameOrSystem() {
        return currentUserOrNull().map(UserPrincipal::username).orElse("system");
    }

    private static Role resolveRole(Collection<? extends GrantedAuthority> authorities) {
        for (GrantedAuthority authority : authorities) {
            String value = authority.getAuthority();
            if (value.startsWith("ROLE_")) {
                try {
                    return Role.valueOf(value.substring(5));
                } catch (IllegalArgumentException ignored) {
                    // fall through to next authority
                }
            }
        }
        return Role.VIEWER;
    }
}
