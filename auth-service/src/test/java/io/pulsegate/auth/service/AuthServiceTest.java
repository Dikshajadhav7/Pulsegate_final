package io.pulsegate.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.Optional;

import io.pulsegate.auth.exception.TooManyLoginAttemptsException;
import io.pulsegate.auth.model.User;
import io.pulsegate.auth.repository.UserRepository;
import io.pulsegate.common.web.ApiException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

class AuthServiceTest {

    private final UserRepository userRepository = mock(UserRepository.class);
    private final PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
    private final JwtService jwtService = mock(JwtService.class);
    private final LoginAttemptService loginAttemptService = mock(LoginAttemptService.class);
    private final WorkspaceService workspaceService = mock(WorkspaceService.class);

    private AuthService authService;

    @BeforeEach
    void setUp() {
        when(passwordEncoder.encode(anyString())).thenAnswer(invocation -> "hashed:" + invocation.getArgument(0));
        when(jwtService.issueAccessToken(anyLong(), anyString(), anyCollection()))
                .thenReturn(new JwtService.IssuedToken("token", 3600));
        authService = new AuthService(userRepository, passwordEncoder, jwtService, loginAttemptService, workspaceService);
    }

    @Test
    void rejectsDuplicateRegistrationCaseInsensitively() {
        when(userRepository.existsByEmail("ops@example.com")).thenReturn(true);

        assertThatThrownBy(() -> authService.register("  Ops@Example.com ", "correct-horse-battery"))
                .isInstanceOfSatisfying(ApiException.class, exception ->
                        assertThat(exception.status()).isEqualTo(HttpStatus.CONFLICT));
        verify(userRepository, never()).save(any());
    }

    @Test
    void recordsFailureAndHidesWhetherTheAccountExists() {
        when(userRepository.findByEmail("ghost@example.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.login("ghost@example.com", "whatever-password", "10.0.0.1"))
                .isInstanceOfSatisfying(ApiException.class, exception -> {
                    assertThat(exception.status()).isEqualTo(HttpStatus.UNAUTHORIZED);
                    assertThat(exception.getMessage()).isEqualTo("Invalid email or password");
                });
        verify(passwordEncoder).matches("whatever-password", "hashed:timing-equalizer-not-a-real-password");
        verify(loginAttemptService).recordFailure("ghost@example.com", "10.0.0.1");
    }

    @Test
    void refusesToCheckPasswordsOnceThrottled() {
        doThrow(new TooManyLoginAttemptsException(Duration.ofSeconds(40)))
                .when(loginAttemptService).assertAllowed("ops@example.com", "10.0.0.1");

        assertThatThrownBy(() -> authService.login("ops@example.com", "correct-horse-battery", "10.0.0.1"))
                .isInstanceOf(TooManyLoginAttemptsException.class);
        verify(userRepository, never()).findByEmail(anyString());
    }

    @Test
    void issuesTokenAndClearsFailuresOnSuccess() {
        User user = new User("ops@example.com", "stored-hash");
        ReflectionTestUtils.setField(user, "id", 42L);
        when(userRepository.findByEmail("ops@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("correct-horse-battery", "stored-hash")).thenReturn(true);

        assertThat(authService.login("ops@example.com", "correct-horse-battery", "10.0.0.1").accessToken())
                .isEqualTo("token");
        verify(loginAttemptService).recordSuccess("ops@example.com");
        verify(loginAttemptService, never()).recordFailure(anyString(), anyString());
    }
}
