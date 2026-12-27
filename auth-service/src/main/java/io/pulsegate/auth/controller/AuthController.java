package io.pulsegate.auth.controller;

import io.pulsegate.auth.dto.AuthResponses;
import io.pulsegate.auth.dto.LoginRequest;
import io.pulsegate.auth.dto.RegisterRequest;
import io.pulsegate.auth.service.AuthService;
import io.pulsegate.common.security.CallerIdentity;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public AuthResponses.Registered register(@Valid @RequestBody RegisterRequest request) {
        return new AuthResponses.Registered(authService.register(request.email(), request.password()));
    }

    /**
     * getRemoteAddr is the real client address because Tomcat's RemoteIpValve
     * (server.forward-headers-strategy=native) unwraps X-Forwarded-For set by
     * the gateway, which sits inside the trusted private address ranges.
     */
    @PostMapping("/login")
    public AuthResponses.Token login(@Valid @RequestBody LoginRequest request, HttpServletRequest servletRequest) {
        return authService.login(request.email(), request.password(), servletRequest.getRemoteAddr());
    }

    @PostMapping("/token")
    public AuthResponses.Token refresh(CallerIdentity caller) {
        return authService.refresh(caller.requireUserId());
    }

    @GetMapping("/me")
    public AuthResponses.CurrentUser me(CallerIdentity caller) {
        return authService.currentUser(caller.requireUserId());
    }
}
