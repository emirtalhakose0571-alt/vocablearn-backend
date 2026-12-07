package com.vocablearn.core.auth;

public record AuthResultDto(String token, AuthUserDto user) {
}
