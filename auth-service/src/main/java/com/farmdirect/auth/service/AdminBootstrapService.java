package com.farmdirect.auth.service;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.farmdirect.auth.model.AuthUser;
import com.farmdirect.auth.model.Role;
import com.farmdirect.auth.repository.AuthUserRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class AdminBootstrapService {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrapService.class);
    private static final String BOOTSTRAP_LOCK_SQL = "SELECT pg_advisory_xact_lock(741852963)";

    private final AuthUserRepository users;
    private final PasswordEncoder passwords;
    private final JdbcTemplate jdbc;

    @Transactional
    public void initialize(String configuredEmail, String configuredPassword) {
        String email = normalizeAndValidateEmail(configuredEmail);
        validatePassword(configuredPassword);

        jdbc.execute(BOOTSTRAP_LOCK_SQL);

        if (users.existsByRole(Role.ADMIN)) {
            log.info("Initial administrator already exists; bootstrap skipped.");
            return;
        }
        if (users.findByEmailIgnoreCase(email).isPresent()) {
            throw new IllegalStateException(
                    "The configured initial administrator email is already used by a non-administrator account.");
        }

        AuthUser admin = new AuthUser();
        admin.setEmail(email);
        admin.setPasswordHash(passwords.encode(configuredPassword));
        admin.setRole(Role.ADMIN);
        admin.setEnabled(true);
        users.saveAndFlush(admin);
        log.info("Created the initial administrator account.");
    }

    private String normalizeAndValidateEmail(String configuredEmail) {
        if (configuredEmail == null || configuredEmail.isBlank()) {
            throw new IllegalStateException("ADMIN_EMAIL must be configured.");
        }
        String email = configuredEmail.trim().toLowerCase(Locale.ROOT);
        if (email.length() > 320 || !email.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) {
            throw new IllegalStateException("ADMIN_EMAIL must be a valid email address.");
        }
        return email;
    }

    private void validatePassword(String configuredPassword) {
        if (configuredPassword == null) {
            throw new IllegalStateException("ADMIN_PASSWORD must be configured.");
        }
        int passwordBytes = configuredPassword.getBytes(StandardCharsets.UTF_8).length;
        if (passwordBytes < 8 || passwordBytes > 72) {
            throw new IllegalStateException("ADMIN_PASSWORD must contain between 8 and 72 UTF-8 bytes.");
        }
    }
}
