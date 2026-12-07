package com.vocablearn.adaptive.dto;

/** {@code score} is weakness as 0–100. */
public record FocusSkillDto(String skillKey, String label, int score) {
}
