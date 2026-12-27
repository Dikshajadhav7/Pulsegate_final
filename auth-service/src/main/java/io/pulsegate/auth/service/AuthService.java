package io.pulsegate.auth.service;

import java.util.Locale;

import io.pulsegate.auth.dto.AuthResponses;
import io.pulsegate.auth.model.User;
import io.pulsegate.auth.repository.UserRepository;
import io.pulsegate.common.web.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);
    private static final String INVALID_CREDENTIALS = "Invalid email or password";

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final LoginAttemptService loginAttemptService;
    private final WorkspaceService workspaceService;
    private final String timingEqualizerHash;

    public AuthService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            LoginAttemptService loginAttemptService,
            WorkspaceService workspaceService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.loginAttemptService = loginAttemptService;
        this.workspaceService = workspaceService;
        // Verifying against this hash when the email is unknown keeps the
        // response time of "no such user" indistinguishable from "wrong password".
        this.timingEqualizerHash = passwordEncoder.encode("timing-equalizer-not-a-real-password");
    }

    @Transactional
    public long register(String email, String rawPassword) {
        String normalizedEmail = normalize(email);
        if (userRepository.existsByEmail(normalizedEmail)) {
            throw ApiException.conflict("An account with this email already exists");
        }
        User user = userRepository.save(new User(normalizedEmail, passwordEncoder.encode(rawPassword)));
        log.info("Registered user {}", user.getId());
        return user.getId();
    }

    @Transactional
    public AuthResponses.Token login(String email, String rawPassword, String clientIp) {
        String normalizedEmail = normalize(email);
        loginAttemptService.assertAllowed(normalizedEmail, clientIp);

        User user = userRepository.findByEmail(normalizedEmail).orElse(null);
        String storedHash = user == null ? timingEqualizerHash : user.getPasswordHash();
        boolean passwordMatches = passwordEncoder.matches(rawPassword, storedHash);

        if (user == null || !passwordMatches) {
            loginAttemptService.recordFailure(normalizedEmail, clientIp);
            throw ApiException.unauthorized(INVALID_CREDENTIALS);
        }

        loginAttemptService.recordSuccess(normalizedEmail);
        if (passwordEncoder.upgradeEncoding(user.getPasswordHash())) {
            user.changePasswordHash(passwordEncoder.encode(rawPassword));
        }
        return issueToken(user);
    }

    @Transactional(readOnly = true)
    public AuthResponses.CurrentUser currentUser(long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> ApiException.unauthorized("User no longer exists"));
        return new AuthResponses.CurrentUser(user.getId(), user.getEmail());
    }

    /**
     * Reissues a token with current memberships. Clients call this after
     * creating or joining a workspace, since the gateway authorises workspace
     * access from the token's claim.
     */
    @Transactional(readOnly = true)
    public AuthResponses.Token refresh(long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> ApiException.unauthorized("User no longer exists"));
        return issueToken(user);
    }

    private AuthResponses.Token issueToken(User user) {
        JwtService.IssuedToken token = jwtService.issueAccessToken(
                user.getId(), user.getEmail(), workspaceService.workspaceIdsForUser(user.getId()));
        return new AuthResponses.Token(token.accessToken(), token.expiresInSeconds());
    }

    private static String normalize(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
