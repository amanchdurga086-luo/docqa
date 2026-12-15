package com.aman.docqa.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import com.aman.docqa.user.User;
import com.aman.docqa.user.UserRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private JwtService jwtService;

    private PasswordEncoder passwordEncoder;
    private AuthService authService;

    @BeforeEach
    void setUp() {
        passwordEncoder = new BCryptPasswordEncoder();
        authService = new AuthService(userRepository, passwordEncoder, jwtService);
    }

    @Test
    void registerNormalizesEmailHashesPasswordAndPersistsUser() {
        when(userRepository.existsByEmail("student@example.com")).thenReturn(false);
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(invocation -> {
            User user = invocation.getArgument(0);
            ReflectionTestUtils.setField(user, "id", UUID.randomUUID());
            return user;
        });

        var saved = authService.register("  Student@Example.COM ", "a-strong-password");

        var captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).saveAndFlush(captor.capture());
        var persisted = captor.getValue();

        assertThat(saved.getEmail()).isEqualTo("student@example.com");
        assertThat(persisted.getPasswordHash()).isNotEqualTo("a-strong-password");
        assertThat(passwordEncoder.matches("a-strong-password", persisted.getPasswordHash())).isTrue();
    }

    @Test
    void registerThrowsWhenEmailAlreadyExists() {
        when(userRepository.existsByEmail("student@example.com")).thenReturn(true);

        assertThatThrownBy(() -> authService.register("STUDENT@example.com", "a-strong-password"))
                .isInstanceOf(EmailAlreadyExistsException.class);

        verify(userRepository, never()).saveAndFlush(any());
    }

    @Test
    void registerConvertsUniqueConstraintRaceToEmailAlreadyExists() {
        when(userRepository.existsByEmail("student@example.com")).thenReturn(false);
        when(userRepository.saveAndFlush(any(User.class)))
                .thenThrow(new DataIntegrityViolationException("uq_users_email"));

        assertThatThrownBy(() -> authService.register("student@example.com", "a-strong-password"))
                .isInstanceOf(EmailAlreadyExistsException.class);
    }

    @Test
    void loginNormalizesEmailVerifiesPasswordAndIssuesToken() {
        var userId = UUID.randomUUID();
        var user = new User("student@example.com", passwordEncoder.encode("a-strong-password"));
        ReflectionTestUtils.setField(user, "id", userId);

        when(userRepository.findByEmail("student@example.com")).thenReturn(Optional.of(user));
        when(jwtService.issueToken(userId)).thenReturn("signed.jwt.token");

        var token = authService.login("  STUDENT@example.com ", "a-strong-password");

        assertThat(token).isEqualTo("signed.jwt.token");
    }

    @Test
    void loginThrowsInvalidCredentialsForUnknownEmailOrWrongPassword() {
        var user = new User("student@example.com", passwordEncoder.encode("correct-password"));
        ReflectionTestUtils.setField(user, "id", UUID.randomUUID());

        when(userRepository.findByEmail("missing@example.com")).thenReturn(Optional.empty());
        when(userRepository.findByEmail("student@example.com")).thenReturn(Optional.of(user));

        assertThatThrownBy(() -> authService.login("missing@example.com", "correct-password"))
                .isInstanceOf(InvalidCredentialsException.class);
        assertThatThrownBy(() -> authService.login("student@example.com", "wrong-password"))
                .isInstanceOf(InvalidCredentialsException.class);

        verify(jwtService, never()).issueToken(any());
    }
}
