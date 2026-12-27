package io.pulsegate.auth.dto;

public final class AuthResponses {

    private AuthResponses() {
    }

    public record Registered(long userId) {
    }

    public record Token(String accessToken, long expiresIn) {
    }

    public record CurrentUser(long userId, String email) {
    }
}
