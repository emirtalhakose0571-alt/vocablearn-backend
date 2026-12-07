package com.vocablearn.adaptive;

import static org.assertj.core.api.Assertions.assertThat;

import com.vocablearn.adaptive.BlankMaker.Cloze;
import org.junit.jupiter.api.Test;

class BlankMakerTest {

	private static Cloze blank(String sentence, String term) {
		return BlankMaker.blank(sentence, term).orElse(null);
	}

	@Test
	void exactAndInflectedForms() {
		assertThat(blank("We adopt new rules.", "adopt").text()).isEqualTo("We _____ new rules.");
		Cloze adopting = blank("Many people are adopting these diets.", "adopt");
		assertThat(adopting.text()).isEqualTo("Many people are _____ these diets.");
		assertThat(adopting.surface()).isEqualTo("adopting");
		assertThat(adopting.inflected()).isTrue();
		assertThat(blank("The text was translated into French.", "translate").surface()).isEqualTo("translated");
		assertThat(blank("She encourages her students.", "encourage").surface()).isEqualTo("encourages");
		assertThat(blank("He studies every night.", "study").surface()).isEqualTo("studies");
		assertThat(blank("The rain stopped at noon.", "stop").surface()).isEqualTo("stopped");
		assertThat(blank("The UN intervened in the conflict.", "intervene in").surface()).isEqualTo("intervened in");
		assertThat(blank("Irrespective of age, everyone may apply.", "irrespective of").text())
				.isEqualTo("_____ age, everyone may apply.");
	}

	@Test
	void rejectsAmbiguousMissingAndAlternates() {
		assertThat(blank("Adopt it, then adopt more.", "adopt")).isNull();
		assertThat(blank("Nothing to see here.", "adopt")).isNull();
		assertThat(blank("Prices rose; in/by contrast, wages fell.", "by contrast")).isNull();
	}

	@Test
	void multiPartTermsGetOneBlankPerPart() {
		Cloze c = blank("She is not only smart but also kind.", "not only ... but also");
		assertThat(c.text()).isEqualTo("She is _____ smart _____ kind.");
		assertThat(c.blanks()).isEqualTo(2);
		assertThat(c.surface()).isEqualTo("not only ... but also");
	}

	@Test
	void cleanTermDropsAlternatesAndRemarks() {
		assertThat(BlankMaker.cleanTerm("so that (T.C) / in order that")).isEqualTo("so that");
	}
}
