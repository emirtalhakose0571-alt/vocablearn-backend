package com.vocablearn.exercise.event;

/** A concrete learnable concept ({@code conj:17}) plus the skill it lives under ({@code conj.cat.3}). */
public record ConceptRef(String conceptKey, String skillKey) {
}
