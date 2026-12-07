package com.vocablearn.adaptive.dto;

/** {@code reason} is set on left items only (why that pair was picked). */
public record PairSideDto(String id, String text, String reason) {
}
