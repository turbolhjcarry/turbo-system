package com.turbo.system.audit;

import static org.assertj.core.api.Assertions.assertThat;

import com.turbo.system.audit.entity.AuditLog;
import com.turbo.system.audit.repository.AuditLogRepository;
import com.turbo.system.common.audit.Audited;
import com.turbo.system.common.security.UserPrincipal;
import com.turbo.system.identity.entity.Role;
import com.turbo.system.identity.entity.User;
import com.turbo.system.identity.repository.UserRepository;
import com.turbo.system.support.AbstractIntegrationTest;
import com.turbo.system.support.TestFixtures;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

class AuditAspectTest extends AbstractIntegrationTest {

    @TestConfiguration
    static class ProbeConfig {

        @Bean
        ProbeService probeService() {
            return new ProbeService();
        }
    }

    static class ProbeService {

        @Audited(action = "PROBE_RUN", entityType = "PROBE")
        public ProbeResult run(Long id) {
            return new ProbeResult(id);
        }
    }

    record ProbeResult(Long id) {
    }

    @Autowired
    private ProbeService probeService;

    @Autowired
    private AuditLogRepository auditLogRepository;

    @Autowired
    private UserRepository userRepository;

    @Test
    void writesAuditEntryWithActorAndEntityId() {
        User admin = TestFixtures.persistUser(userRepository, Role.ADMIN);
        UserPrincipal principal = new UserPrincipal(admin.getId(), admin.getUsername(), Role.ADMIN);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                principal, null, List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));
        try {
            probeService.run(42L);
        } finally {
            SecurityContextHolder.clearContext();
        }

        List<AuditLog> entries = auditLogRepository.findAll().stream()
                .filter(entry -> "PROBE_RUN".equals(entry.getAction()))
                .toList();
        assertThat(entries).isNotEmpty();
        AuditLog entry = entries.get(entries.size() - 1);
        assertThat(entry.getEntityId()).isEqualTo("42");
        assertThat(entry.getActor()).isEqualTo(admin.getUsername());
        assertThat(entry.getEntityType()).isEqualTo("PROBE");
    }
}
