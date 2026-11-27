package com.round13.backend.module.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record FirstPasswordRequest(
        @NotBlank String phone,
        @NotBlank @Size(min = 8, max = 72) String password,
        @NotBlank String passwordConfirmation
) {
}
