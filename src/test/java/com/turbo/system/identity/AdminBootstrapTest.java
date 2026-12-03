package com.turbo.system.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.turbo.system.identity.entity.Role;
import com.turbo.system.identity.entity.User;
import com.turbo.system.identity.repository.UserRepository;
import com.turbo.system.identity.service.AdminBootstrap;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.password.PasswordEncoder;

class AdminBootstrapTest {

    private final UserRepository userRepository = mock(UserRepository.class);
    private final PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
    private final AdminBootstrap bootstrap = new AdminBootstrap(userRepository, passwordEncoder,
            "admin", "Admin@123456", "admin@turbo.local");

    @Test
    void createsAdminWhenMissing() {
        when(userRepository.existsByUsername("admin")).thenReturn(false);
        when(passwordEncoder.encode("Admin@123456")).thenReturn("hashed");

        bootstrap.run(null);

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());
        User saved = captor.getValue();
        assertThat(saved.getUsername()).isEqualTo("admin");
        assertThat(saved.getEmail()).isEqualTo("admin@turbo.local");
        assertThat(saved.getRole()).isEqualTo(Role.ADMIN);
        assertThat(saved.isEnabled()).isTrue();
        assertThat(saved.getPasswordHash()).isEqualTo("hashed");
    }

    @Test
    void leavesExistingUserUntouched() {
        when(userRepository.existsByUsername("admin")).thenReturn(true);

        bootstrap.run(null);

        verify(userRepository, never()).save(any(User.class));
    }
}
