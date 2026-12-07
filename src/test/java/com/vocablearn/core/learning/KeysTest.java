package com.vocablearn.core.learning;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class KeysTest {

	@Test
	void skillAncestors() {
		assertThat(SkillKeys.ancestors("grammar.tense.past_perfect")).containsExactly("grammar.tense", "grammar");
		assertThat(SkillKeys.ancestors("vocab")).isEmpty();
		assertThat(SkillKeys.parent("conj.cat.3")).isEqualTo("conj.cat");
		assertThat(SkillKeys.root("conj.cat.3")).isEqualTo("conj");
		assertThat(SkillKeys.reading("MAIN_IDEA")).isEqualTo("reading.main_idea");
		assertThat(SkillKeys.exam("RESTATEMENT")).isEqualTo("exam.restatement");
	}

	@Test
	void conceptKeyParts() {
		assertThat(ConceptKeys.vocab(412L)).isEqualTo("vocab:412");
		assertThat(ConceptKeys.kindOf("conj:17")).isEqualTo("conj");
		assertThat(ConceptKeys.idOf("modal:9")).isEqualTo(9L);
		assertThat(ConceptKeys.idOf("form:past_perfect")).isNull();
		assertThat(ConceptKeys.kindOf(ConceptKeys.modalWord("must"))).isEqualTo("mword");
	}
}
