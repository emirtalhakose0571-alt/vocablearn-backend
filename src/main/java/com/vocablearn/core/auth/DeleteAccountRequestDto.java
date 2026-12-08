package com.vocablearn.core.auth;

import jakarta.validation.constraints.NotBlank;

public record DeleteAccountRequestDto(@NotBlank String currentPassword) {
}
