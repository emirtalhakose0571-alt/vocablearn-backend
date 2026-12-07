package com.vocablearn.core.auth;

public record AuthUserDto(Long id, String email, String displayName, String role) {
}
