package com.mvs.messenger.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record RegisterRequest(

        @NotBlank(message = "Username is required")
        @Size(min = 3, max = 32, message = "Username must be 3 to 32 characters")
        @Pattern(regexp = "^[a-zA-Z0-9_]+$", message = "Letters, digits and underscore only")
        String username,

        @NotBlank(message = "Name is required")
        @Size(max = 64, message = "Name must be at most 64 characters")
        String displayName,

        @NotBlank(message = "Password is required")
        @Size(min = 6, max = 128, message = "Password must be at least 6 characters")
        String password,

        /** EC P-256 public key, X.509 encoded and Base64 wrapped. Generated on the device. */
        String publicKey
) {}
