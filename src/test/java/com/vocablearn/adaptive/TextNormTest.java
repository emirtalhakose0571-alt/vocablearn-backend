package com.vocablearn.adaptive;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TextNormTest {

	@Test
	void normalisesAndSplitsGlosses() {
		assertThat(TextNorm.norm("  Not only ... But ALSO. ")).isEqualTo("not only but also");
		assertThat(TextNorm.glosses("olgu, olay; vaka (tıp)")).containsExactly("olgu", "olay", "vaka");
		assertThat(TextNorm.glossesOverlap("-e rağmen, karşın", "karşın")).isTrue();
		assertThat(TextNorm.glossesOverlap("çünkü", "bu nedenle")).isFalse();
	}

	@Test
	void verbGlossAndEditDistance() {
		assertThat(TextNorm.isVerbGloss("benimsemek, kabul etmek")).isTrue();
		assertThat(TextNorm.isVerbGloss("eğilim")).isFalse();
		assertThat(TextNorm.editDistance("adopt", "adapt", 2)).isEqualTo(1);
		assertThat(TextNorm.editDistance("adopt", "elephant", 2)).isEqualTo(3);
	}
}
