package io.pulsegate.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RegisterRequest(
        @NotBlank @Email @Size(max = 255) String email,
        // The upper bound caps the cost an attacker can force onto Argon2.
        @NotBlank @Size(min = 12, max = 128) String password) {
}
