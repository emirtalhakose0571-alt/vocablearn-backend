package com.vocablearn.adaptive.dto;

/** {@code size} is optional; clamped to [5, 30], default 15. */
public record CreateSessionRequestDto(Integer size) {
}
