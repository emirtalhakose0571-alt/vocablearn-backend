package com.vocablearn.content.quiz;

import static org.assertj.core.api.Assertions.assertThat;

import com.vocablearn.content.quiz.GrammarFormClassifier.FormTag;
import java.io.InputStream;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

class GrammarFormClassifierTest {

	private static FormTag tag(String phrase) {
		return GrammarFormClassifier.classify(phrase);
	}

	@Test
	void reviewRegressions_copulasNegationsAndBareAuxiliaries() {
		assertThat(tag("was").code()).isEqualTo("simple_past");
		assertThat(tag("were").code()).isEqualTo("simple_past");
		assertThat(tag("had").code()).isEqualTo("simple_past");
		assertThat(tag("didn't go").code()).isEqualTo("simple_past");
		assertThat(tag("is able to").passive()).isFalse();

		FormTag mustBe = tag("must be");
		assertThat(mustBe.passive()).isFalse();
		assertThat(mustBe.modalWord()).isEqualTo("must");
		assertThat(tag("could have been").code()).isEqualTo("modal_have_v3");
		assertThat(tag("could have been").passive()).isFalse();
		assertThat(tag("used to be").passive()).isFalse();
		assertThat(tag("will have been").code()).isEqualTo("future_perfect");

		FormTag didNotHaveTo = tag("did not have to be built");
		assertThat(didNotHaveTo.code()).isEqualTo("modal_be_v3");
		assertThat(didNotHaveTo.modalWord()).isEqualTo("did have to");
		assertThat(tag("need not have been built").code()).isEqualTo("modal_have_been_v3");
		assertThat(tag("needn't have been built").modalWord()).isEqualTo("need");
		assertThat(tag("hasn't arrived").code()).isEqualTo("present_perfect");
		assertThat(tag("wasn't built").code()).isEqualTo("simple_past_passive");

		assertThat(tag("will be shown").code()).isEqualTo("future_passive");
		assertThat(tag("will be blasted off").code()).isEqualTo("future_passive");
		assertThat(tag("sing").code()).isEqualTo("simple_present");
		assertThat(tag("need").code()).isEqualTo("simple_present");
		assertThat(tag("have already been learning").code()).isEqualTo("present_perfect_continuous");
	}

	@Test
	void tenses() {
		assertThat(tag("had been").code()).isEqualTo("past_perfect");
		assertThat(tag("had turned").baseSkill()).isEqualTo("grammar.tense.past_perfect");
		assertThat(tag("have not been allowed").code()).isEqualTo("present_perfect_passive");
		assertThat(tag("have not been allowed").passive()).isTrue();
		assertThat(tag("came").code()).isEqualTo("simple_past");
		assertThat(tag("delivered").code()).isEqualTo("simple_past");
		assertThat(tag("progress").code()).isEqualTo("simple_present");
		assertThat(tag("is being built").code()).isEqualTo("present_continuous_passive");
		assertThat(tag("will have finished").code()).isEqualTo("future_perfect");
		assertThat(tag("will be completed").code()).isEqualTo("future_passive");
		assertThat(tag("won't change").code()).isEqualTo("future_simple");
	}

	@Test
	void modalsAndNonFinite() {
		FormTag mustHaveBeen = tag("must have been observed");
		assertThat(mustHaveBeen.code()).isEqualTo("modal_have_been_v3");
		assertThat(mustHaveBeen.passive()).isTrue();
		assertThat(mustHaveBeen.modalWord()).isEqualTo("must");
		assertThat(mustHaveBeen.baseSkill()).isEqualTo("grammar.modal.perfect");
		assertThat(tag("could not have known").modalWord()).isEqualTo("could");
		assertThat(tag("to be delivered").code()).isEqualTo("to_be_v3");
		assertThat(tag("to be delivered").passive()).isTrue();
		assertThat(tag("Having followed").code()).isEqualTo("having_v3");
		assertThat(tag("referring").baseSkill()).isEqualTo("grammar.gerund_infinitive.gerund");
	}

	@Test
	void optionsSplitPerBlank() {
		List<FormTag> tags = GrammarFormClassifier.classifyOption("had turned / to be delivered");
		assertThat(tags).extracting(FormTag::code).containsExactly("past_perfect", "to_be_v3");
		assertThat(GrammarFormClassifier.skillKeysOf("had turned / to be delivered")).containsExactly(
				"grammar.tense.past_perfect", "grammar.gerund_infinitive.infinitive", "grammar.passive");
	}

	@Test
	void everyGrammarSeedQuestionGetsTagged() throws Exception {
		ObjectMapper mapper = JsonMapper.builder().build();
		List<SeedQuizSet> sets;
		try (InputStream in = new ClassPathResource("data/quizzes-seed.json").getInputStream()) {
			sets = mapper.readValue(in, new TypeReference<List<SeedQuizSet>>() {
			});
		}
		SeedQuizSet grammar = sets.stream().filter(s -> "GRAMMAR".equals(s.kind())).findFirst().orElseThrow();
		assertThat(grammar.questions()).hasSizeGreaterThan(100);
		for (SeedQuizQuestion q : grammar.questions()) {
			for (String option : List.of(q.optionA(), q.optionB(), q.optionC(), q.optionD(), q.optionE())) {
				GrammarFormClassifier.classifyOption(option);
			}
			QuizQuestion question = new QuizQuestion();
			question.setOptionA(q.optionA());
			question.setOptionB(q.optionB());
			question.setOptionC(q.optionC());
			question.setOptionD(q.optionD());
			question.setOptionE(q.optionE());
			question.setCorrectOption(q.correctOption());
			assertThat(QuizSkillTagger.skillKeyList("GRAMMAR", question)).as("question %d", q.order()).isNotEmpty();
		}
	}
}
