package com.farmdirect.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.server.ResponseStatusException;
import com.farmdirect.auth.dto.AuthRequests;
import com.farmdirect.auth.client.ConsumerOwnershipClient;
import com.farmdirect.auth.client.FarmerOwnershipClient;
import com.farmdirect.auth.model.AuthUser;
import com.farmdirect.auth.model.Role;
import com.farmdirect.auth.repository.AuthUserRepository;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {
    @Mock AuthUserRepository users;
    @Mock ConsumerOwnershipClient consumers;
    @Mock FarmerOwnershipClient farmers;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    @Test
    void registrationHashesPasswordAndIssuesBearerToken() {
        TokenService tokens = new TokenService("ZmFybWRpcmVjdC10ZXN0LXNlY3JldC1rZXktMzItYnl0ZXM=");
        AuthService service = new AuthService(users, encoder, tokens, consumers, farmers);
        AuthUser[] stored = new AuthUser[1];
        when(users.existsByEmailIgnoreCase("buyer@example.test")).thenReturn(false);
        when(users.save(org.mockito.ArgumentMatchers.any())).thenAnswer(call -> {
            AuthUser user = call.getArgument(0); user.setId(5L); stored[0] = user; return user;
        });
        AuthRequests.Token token = service.register(new AuthRequests.Register("buyer@example.test", "password-123", Role.CONSUMER));
        assertThat(token.accessToken()).isNotBlank();
        assertThat(token.tokenType()).isEqualTo("Bearer");
        assertThat(token.role()).isEqualTo("CONSUMER");
        assertThat(encoder.matches("password-123", stored[0].getPasswordHash())).isTrue();
    }

    @Test
    void doesNotAllowAdminSelfRegistration() {
        AuthService service = new AuthService(users, encoder, new TokenService("ZmFybWRpcmVjdC10ZXN0LXNlY3JldC1rZXktMzItYnl0ZXM="), consumers, farmers);
        assertThatThrownBy(() -> service.register(new AuthRequests.Register("admin@example.test", "password-123", Role.ADMIN)))
                .isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void loginRejectsWrongPasswordAndAcceptsMatchingBcryptHash() {
        AuthUser user = new AuthUser(); user.setId(9L); user.setEmail("buyer@example.test"); user.setRole(Role.CONSUMER); user.setPasswordHash(encoder.encode("password-123"));
        when(users.findByEmailIgnoreCase("buyer@example.test")).thenReturn(Optional.of(user));
        AuthService service = new AuthService(users, encoder, new TokenService("ZmFybWRpcmVjdC10ZXN0LXNlY3JldC1rZXktMzItYnl0ZXM="), consumers, farmers);
        assertThat(service.login(new AuthRequests.Login("buyer@example.test", "password-123")).accessToken()).isNotBlank();
        assertThatThrownBy(() -> service.login(new AuthRequests.Login("buyer@example.test", "wrong-password")))
                .isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void preventsLinkingAProfileOwnedByAnotherAccount() {
        AuthUser user = new AuthUser();
        user.setId(11L);
        user.setEmail("buyer@example.test");
        user.setRole(Role.CONSUMER);
        when(users.findByEmailIgnoreCase("buyer@example.test")).thenReturn(Optional.of(user));
        when(consumers.isOwnedBy(42L, "buyer@example.test")).thenReturn(false);
        AuthService service = new AuthService(users, encoder,
                new TokenService("ZmFybWRpcmVjdC10ZXN0LXNlY3JldC1rZXktMzItYnl0ZXM="), consumers, farmers);

        assertThatThrownBy(() -> service.linkProfile("buyer@example.test", 42L))
                .isInstanceOf(ResponseStatusException.class);
        verify(users, never()).save(user);
    }

    @Test
    void rejectsChangingAnAlreadyLinkedProfile() {
        AuthUser user = new AuthUser();
        user.setId(11L);
        user.setEmail("buyer@example.test");
        user.setRole(Role.CONSUMER);
        user.setProfileId(10L);
        when(users.findByEmailIgnoreCase("buyer@example.test")).thenReturn(Optional.of(user));
        when(consumers.isOwnedBy(42L, "buyer@example.test")).thenReturn(true);
        AuthService service = new AuthService(users, encoder,
                new TokenService("ZmFybWRpcmVjdC10ZXN0LXNlY3JldC1rZXktMzItYnl0ZXM="), consumers, farmers);

        assertThatThrownBy(() -> service.linkProfile("buyer@example.test", 42L))
                .isInstanceOf(ResponseStatusException.class);
        verify(users, never()).save(user);
    }
}
