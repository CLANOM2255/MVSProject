package com.mvs.messenger.dto;

import jakarta.validation.constraints.NotBlank;

public record PublicKeyRequest(
        @NotBlank(message = "Public key is required") String publicKey
) {}
