package com.farmdirect.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import com.farmdirect.auth.model.AuthUser;
import com.farmdirect.auth.model.Role;
import com.farmdirect.auth.repository.AuthUserRepository;

@ExtendWith(MockitoExtension.class)
class AdminBootstrapServiceTest {

    @Mock AuthUserRepository users;
    @Mock JdbcTemplate jdbc;
    private final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder();

    @Test
    void createsNormalizedEnabledAdminWithHashedPasswordOnFirstStartup() {
        when(users.existsByRole(Role.ADMIN)).thenReturn(false);
        when(users.findByEmailIgnoreCase("admin@example.invalid")).thenReturn(Optional.empty());

        AdminBootstrapService service = new AdminBootstrapService(users, passwords, jdbc);
        service.initialize(" Admin@Example.Invalid ", "private-bootstrap-password");

        ArgumentCaptor<AuthUser> saved = ArgumentCaptor.forClass(AuthUser.class);
        verify(users).saveAndFlush(saved.capture());
        AuthUser admin = saved.getValue();
        assertThat(admin.getEmail()).isEqualTo("admin@example.invalid");
        assertThat(admin.getRole()).isEqualTo(Role.ADMIN);
        assertThat(admin.isEnabled()).isTrue();
        assertThat(admin.getProfileId()).isNull();
        assertThat(admin.getPasswordHash()).isNotEqualTo("private-bootstrap-password");
        assertThat(passwords.matches("private-bootstrap-password", admin.getPasswordHash())).isTrue();
        verify(jdbc).execute("SELECT pg_advisory_xact_lock(741852963)");
    }

    @Test
    void doesNotDuplicateOrModifyAnExistingAdminOnRestart() {
        when(users.existsByRole(Role.ADMIN)).thenReturn(true);

        AdminBootstrapService service = new AdminBootstrapService(users, passwords, jdbc);
        service.initialize("admin@example.invalid", "new-password-that-must-not-be-used");
        service.initialize("admin@example.invalid", "different-password-that-must-not-be-used");

        verify(users, never()).saveAndFlush(any());
        verify(users, never()).findByEmailIgnoreCase(any());
    }

    @Test
    void refusesToReplaceAnExistingNonAdminAccountAtConfiguredEmail() {
        AuthUser existing = new AuthUser();
        existing.setEmail("admin@example.invalid");
        existing.setRole(Role.CONSUMER);
        existing.setPasswordHash("existing-hash");
        when(users.existsByRole(Role.ADMIN)).thenReturn(false);
        when(users.findByEmailIgnoreCase("admin@example.invalid")).thenReturn(Optional.of(existing));

        AdminBootstrapService service = new AdminBootstrapService(users, passwords, jdbc);

        assertThatThrownBy(() -> service.initialize("admin@example.invalid", "private-password"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("already used");
        assertThat(existing.getRole()).isEqualTo(Role.CONSUMER);
        assertThat(existing.getPasswordHash()).isEqualTo("existing-hash");
        verify(users, never()).saveAndFlush(any());
    }

    @Test
    void rejectsInvalidBootstrapPasswordBeforeWritingAnAccount() {
        AdminBootstrapService service = new AdminBootstrapService(users, passwords, jdbc);

        assertThatThrownBy(() -> service.initialize("admin@example.invalid", "short"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("ADMIN_PASSWORD");
        verify(users, never()).saveAndFlush(any());
    }
}
