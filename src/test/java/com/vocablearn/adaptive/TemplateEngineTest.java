package com.vocablearn.adaptive;

import static org.assertj.core.api.Assertions.assertThat;

import com.vocablearn.adaptive.ContentIndex.ConceptItem;
import com.vocablearn.adaptive.ContentIndex.Snapshot;
import com.vocablearn.adaptive.PlannedUnit.Reason;
import com.vocablearn.exercise.session.IssuedItem;
import com.vocablearn.exercise.session.IssuedOption;
import com.vocablearn.exercise.session.IssuedPair;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import org.junit.jupiter.api.Test;

class TemplateEngineTest {

	private final Snapshot index;

	TemplateEngineTest() {
		List<ConceptItem> all = new ArrayList<>(Fixtures.vocabulary());
		all.addAll(Fixtures.conjunctions());
		index = Fixtures.snapshot(all, List.of(),
				List.of("Several companies have adopted a four-day working week this year."));
	}

	private static PlannedUnit unit(ConceptItem c, int reps) {
		return PlannedUnit.concept(Reason.NEW, c.conceptKey(), c.skillKey(), reps, 0);
	}

	@Test
	void ladderFollowsTheReviewStage() {
		Random noBump = new Random(0) {
			@Override
			public double nextDouble() {
				return 0.99;
			}
		};
		assertThat(TemplateEngine.ladder("vocab", 0, noBump).get(0)).isEqualTo(Template.VOCAB_MC_MEANING);
		assertThat(TemplateEngine.ladder("vocab", 1, noBump).get(0)).isEqualTo(Template.VOCAB_MC_TERM);
		assertThat(TemplateEngine.ladder("vocab", 5, noBump).get(0)).isEqualTo(Template.VOCAB_CLOZE);
		assertThat(TemplateEngine.ladder("conj", 1, noBump).get(0)).isEqualTo(Template.CONJ_MC_GROUP);
	}

	@Test
	void clozeHidesTheAnswer_hasFiveOptions_exactlyOneCorrect() {
		ConceptItem adopt = index.byConceptKey().get("vocab:1");
		for (long seed = 1; seed <= 10; seed++) {
			IssuedItem item = TemplateEngine.render(Template.VOCAB_CLOZE, adopt, unit(adopt, 2), index, UserContext.empty(),
					"i1", new Random(seed)).orElseThrow();
			assertThat(item.getPrompt()).contains(BlankMaker.BLANK).doesNotContainIgnoringCase("adopt");
			assertThat(item.getOptions()).hasSize(5);
			assertThat(item.getOptions()).filteredOn(o -> o.getOptionId().equals(item.getCorrectOptionId()))
					.singleElement().extracting(IssuedOption::getText).isEqualTo("adopt");
			assertThat(item.getInstruction()).contains("yalın"); // "adopting"/"adopted" are inflected
		}
	}

	@Test
	void unblankableClozeFallsBackDownTheLadder() {
		ConceptItem noExample = Fixtures.vocab(50, 1, "zeal", "şevk", null);
		List<ConceptItem> all = new ArrayList<>(Fixtures.vocabulary());
		all.add(noExample);
		Snapshot idx = Fixtures.snapshot(all, List.of(), List.of());
		IssuedItem item = TemplateEngine.renderConcept(unit(noExample, 2), idx, UserContext.empty(), "i1", new Random(1))
				.orElseThrow();
		assertThat(item.getTemplate()).isNotEqualTo(Template.VOCAB_CLOZE.name());
	}

	@Test
	void conjunctionWithoutMeaningStillRendersAsGroupQuestion() {
		ConceptItem bare = Fixtures.conj(150, 1, "ZITLIK", "whereas", "", "Some like tea, whereas others prefer coffee.");
		List<ConceptItem> all = new ArrayList<>(Fixtures.conjunctions());
		all.add(bare);
		Snapshot idx = Fixtures.snapshot(all, List.of(), List.of());
		Optional<IssuedItem> item = TemplateEngine.render(Template.CONJ_MC_GROUP, bare, unit(bare, 1), idx,
				UserContext.empty(), "i1", new Random(2));
		assertThat(item).isPresent();
		assertThat(TemplateEngine.render(Template.CONJ_MC_MEANING, bare, unit(bare, 0), idx, UserContext.empty(), "i1",
				new Random(2))).isEmpty();
	}

	@Test
	void matchingFoldsFourToFivePairsWithDistinctMeanings() {
		List<PlannedUnit> units = Fixtures.vocabulary().stream().limit(6).map(c -> unit(c, 0)).toList();
		IssuedItem item = TemplateEngine.renderMatching(units, index, false, "i1", new Random(4)).orElseThrow();
		assertThat(item.getPairs()).hasSizeBetween(4, 5);
		assertThat(item.getPairs()).extracting(IssuedPair::getLeftId).doesNotHaveDuplicates();
		assertThat(TemplateValidator.validate(item, null)).isEmpty();
	}

	@Test
	void matchingNeverAdmitsASecondCorrectPair() {
		// "for" is in two groups; with the other group also on the right side, either match would be right.
		List<ConceptItem> conj = new ArrayList<>(Fixtures.conjunctions());
		conj.add(Fixtures.conj(120, 2, "SEBEP", "for", "çünkü (resmi)", null));
		conj.add(Fixtures.conj(121, 4, "AMAÇ", "for", "için", null));
		Snapshot idx = Fixtures.snapshot(conj, List.of(), List.of());
		List<PlannedUnit> units = new ArrayList<>();
		units.add(unit(idx.byConceptKey().get("conj:120"), 1));
		for (String key : List.of("conj:105", "conj:101", "conj:104", "conj:106", "conj:107")) {
			units.add(unit(idx.byConceptKey().get(key), 1));
		}
		IssuedItem item = TemplateEngine.renderMatching(units, idx, true, "i1", new Random(1)).orElseThrow();
		List<String> rights = item.getPairs().stream().map(IssuedPair::getRightText).toList();
		boolean forIncluded = item.getPairs().stream().anyMatch(p -> p.getLeftText().equals("for"));
		assertThat(forIncluded).isTrue(); // first in line
		assertThat(rights).doesNotContain("AMAÇ"); // so "so that" (AMAÇ) had to be left out

		// Vocabulary: another sense of a repeated word must not match a different pair's meaning.
		List<ConceptItem> words = new ArrayList<>(Fixtures.vocabulary());
		words.add(Fixtures.vocab(60, 2, "decline", "reddetmek", null));
		words.add(Fixtures.vocab(61, 2, "refuse", "reddetmek", null));
		Snapshot v = Fixtures.snapshot(words, List.of(), List.of());
		List<PlannedUnit> vu = new ArrayList<>();
		for (String key : List.of("vocab:5", "vocab:61", "vocab:2", "vocab:3", "vocab:6")) {
			vu.add(unit(v.byConceptKey().get(key), 0));
		}
		IssuedItem vItem = TemplateEngine.renderMatching(vu, v, false, "i1", new Random(1)).orElseThrow();
		assertThat(vItem.getPairs()).extracting(IssuedPair::getLeftText).doesNotContain("refuse");
	}

	@Test
	void validatorRejectsBrokenItems() {
		ConceptItem adopt = index.byConceptKey().get("vocab:1");
		IssuedItem item = TemplateEngine.render(Template.VOCAB_MC_MEANING, adopt, unit(adopt, 0), index,
				UserContext.empty(), "i1", new Random(1)).orElseThrow();
		assertThat(TemplateValidator.validate(item, null)).isEmpty();

		item.getOptions().get(0).setText(item.getOptions().get(1).getText());
		assertThat(TemplateValidator.validate(item, null)).isNotEmpty();

		IssuedItem fourOptions = TemplateEngine.render(Template.VOCAB_MC_MEANING, adopt, unit(adopt, 0), index,
				UserContext.empty(), "i1", new Random(1)).orElseThrow();
		fourOptions.getOptions().remove(4);
		assertThat(TemplateValidator.validate(fourOptions, null)).isNotEmpty();

		IssuedItem leak = TemplateEngine.render(Template.VOCAB_CLOZE, adopt, unit(adopt, 2), index, UserContext.empty(), "i1",
				new Random(1)).orElseThrow();
		leak.setPrompt(leak.getPrompt() + " adopt");
		assertThat(TemplateValidator.validate(leak, "adopted")).isNotEmpty();
	}
}
