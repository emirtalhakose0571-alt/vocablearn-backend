package com.vocablearn.resources;

import static org.assertj.core.api.Assertions.assertThat;

import com.vocablearn.content.quiz.QuizSetKind;
import com.vocablearn.resources.ResourceTextParser.Parsed;
import java.util.List;
import org.junit.jupiter.api.Test;

class ResourceTextParserTest {

	@Test
	void parsesQuestionBookletWithAnswerKey() {
		String text = """
				YDS DENEME 1
				1. The committee ---- the proposal before the deadline
				passed last week.
				A) must have rejected  B) rejects
				C) will reject  D) is rejecting
				E) has been rejecting
				2. Scientists ---- that the climate is changing rapidly.
				A) claim
				B) claiming
				C) to claim
				D) claimed to
				E) being claimed
				3. This one has no options at all and should become prose.

				CEVAP ANAHTARI
				1-A 2-A
				""";
		Parsed p = ResourceTextParser.parse(text);
		assertThat(p.questions()).hasSize(2);
		assertThat(p.questions().get(0).prompt()).startsWith("The committee ----").endsWith("passed last week.");
		assertThat(p.questions().get(0).options()).containsExactly("must have rejected", "rejects", "will reject",
				"is rejecting", "has been rejecting");
		assertThat(p.questions().get(0).correct()).isEqualTo("A");
		assertThat(p.unansweredQuestions()).isZero();
		assertThat(ResourceServiceImpl.guessKind(p.questions())).isEqualTo(QuizSetKind.GRAMMAR);
	}

	@Test
	void inlineAnswerWinsAndUnansweredQuestionsAreCounted() {
		String text = """
				1. She ---- to the meeting yesterday.
				A) go B) went C) goes D) going E) gone
				Cevap: B
				2. He ---- here since 2010.
				A) lives B) lived C) has lived D) living E) live
				""";
		Parsed p = ResourceTextParser.parse(text);
		assertThat(p.questions()).hasSize(1);
		assertThat(p.questions().get(0).correct()).isEqualTo("B");
		assertThat(p.questions().get(0).options().get(4)).isEqualTo("gone");
		assertThat(p.unansweredQuestions()).isEqualTo(1);
	}

	@Test
	void parsesWordListAndProseWithExamples() {
		String text = """
				Word List
				abandon - terk etmek
				resilient : dayanıklı
				scrutiny (n) = inceleme
				mitigate - hafifletmek

				Urban gardens are becoming more common in large cities. Many residents abandon
				their lawns to grow food instead. Experts say that these gardens make neighbourhoods
				more resilient to sudden price changes.

				12
				""";
		Parsed p = ResourceTextParser.parse(text);
		assertThat(p.words()).extracting(ResourceTextParser.Word::term)
				.containsExactly("abandon", "resilient", "scrutiny", "mitigate");
		assertThat(p.words().get(1).meaning()).isEqualTo("dayanıklı");
		assertThat(p.words().get(0).example()).contains("abandon their lawns");
		assertThat(p.words().get(3).example()).isNull();
		assertThat(p.sentenceCount()).isEqualTo(3);
		assertThat(p.questions()).isEmpty();
	}

	@Test
	void dropsTurkishAndGarbageLinesFromProse() {
		String text = """
				Bu bir Türkçe açıklama cümlesidir ve alınmamalıdır.
				The results of the study were published in a major journal. Dr. Smith led the team.
				%%% ### 12 ### %%%
				""";
		Parsed p = ResourceTextParser.parse(text);
		List<String> sentences = p.paragraphs().stream().flatMap(List::stream).toList();
		assertThat(sentences).containsExactly("The results of the study were published in a major journal.",
				"Dr. Smith led the team.");
	}

	@Test
	void emptyTextIsEmpty() {
		assertThat(ResourceTextParser.parse("   \n\n").isEmpty()).isTrue();
	}

	@Test
	void titleFallsBackToFileName() {
		assertThat(ResourceServiceImpl.resolveTitle(null, "dir/my_vocab_list.PDF")).isEqualTo("my vocab list");
		assertThat(ResourceServiceImpl.resolveTitle("  Kitap 1 ", "a.pdf")).isEqualTo("Kitap 1");
	}
}
