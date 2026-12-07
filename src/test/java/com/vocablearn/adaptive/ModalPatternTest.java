package com.vocablearn.adaptive;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ModalPatternTest {

	@Test
	void headIsTheLiteralRunBeforeThePlaceholder() {
		assertThat(ModalPattern.head("must have V3")).isEqualTo("must have");
		assertThat(ModalPattern.head("be used to + Ving")).isEqualTo("be used to");
		assertThat(ModalPattern.head("would rather + V1 (than V1)")).isEqualTo("would rather");
		assertThat(ModalPattern.head("managed to")).isEqualTo("managed to");
	}

	@Test
	void blanksTheHeadAndKeepsTheVerb() {
		assertThat(ModalPattern.blank("He must have left early.", "must have V3").orElseThrow().text())
				.isEqualTo("He _____ left early.");
		assertThat(ModalPattern.blank("She is able to swim.", "be able to").orElseThrow().surface()).isEqualTo("is able to");
		assertThat(ModalPattern.blank("I would rather stay home.", "would rather + V1 (than V1)").orElseThrow().text())
				.isEqualTo("I _____ stay home.");
		assertThat(ModalPattern.blank("Nothing modal here.", "must have V3")).isEmpty();
	}

	@Test
	void fitsDetectsASecondCorrectHead() {
		assertThat(ModalPattern.fits("be able to", "was able to")).isTrue();
		assertThat(ModalPattern.fits("must have V3", "could have")).isFalse();
	}
}
