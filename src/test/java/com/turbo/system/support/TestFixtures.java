package com.turbo.system.support;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.turbo.system.common.security.UserPrincipal;
import com.turbo.system.identity.entity.Role;
import com.turbo.system.identity.entity.User;
import com.turbo.system.identity.repository.UserRepository;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;

public final class TestFixtures {

    /**
     * BCrypt hash of "password", only used so persisted rows look realistic.
     */
    public static final String PASSWORD_HASH = "$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy";

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private TestFixtures() {
    }

    public static User persistUser(UserRepository repository, Role role) {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        User user = new User();
        user.setUsername("user-" + suffix);
        user.setEmail("user-" + suffix + "@turbo.local");
        user.setPasswordHash(PASSWORD_HASH);
        user.setDisplayName("Test " + role.name());
        user.setRole(role);
        user.setEnabled(true);
        return repository.save(user);
    }

    public static RequestPostProcessor as(UserPrincipal principal) {
        UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken(
                principal, null,
                List.of(new SimpleGrantedAuthority("ROLE_" + principal.role().name())));
        return SecurityMockMvcRequestPostProcessors.authentication(authentication);
    }

    public static RequestPostProcessor asEngineer(User user) {
        return as(new UserPrincipal(user.getId(), user.getUsername(), user.getRole()));
    }

    public static JsonNode json(MvcResult result) throws Exception {
        String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        return MAPPER.readTree(body);
    }

    public static String uniqueSuffix() {
        return UUID.randomUUID().toString().substring(0, 6).toUpperCase();
    }
}
