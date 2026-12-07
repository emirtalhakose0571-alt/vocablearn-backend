package com.vocablearn.adaptive;

import static org.assertj.core.api.Assertions.assertThat;

import com.vocablearn.adaptive.ContentIndex.ConceptItem;
import com.vocablearn.adaptive.ContentIndex.Snapshot;
import com.vocablearn.adaptive.DistractorSelector.Candidate;
import com.vocablearn.adaptive.DistractorSelector.Side;
import com.vocablearn.adaptive.DistractorSelector.Tier;
import com.vocablearn.analysis.WeaknessQueryService.ConfusedConcept;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

class DistractorSelectorTest {

	private final List<ConceptItem> words = new ArrayList<>(Fixtures.vocabulary());
	private final Snapshot index;

	DistractorSelectorTest() {
		// Same word again under another passage (repeats exist in the real data), and a synonym of "enhance".
		words.add(Fixtures.vocab(11, 2, "adopt", "evlat edinmek", "They adopted a child."));
		words.add(Fixtures.vocab(12, 2, "improve", "geliştirmek", "Practice will improve your English."));
		List<ConceptItem> all = new ArrayList<>(words);
		all.addAll(Fixtures.conjunctions());
		index = Fixtures.snapshot(all, List.of(), List.of());
	}

	private ConceptItem item(String key) {
		return index.byConceptKey().get(key);
	}

	@Test
	void confusersComeFirst_cappedAtTwo_thenWeakSiblings() {
		UserContext user = new UserContext(7L,
				List.of(Fixtures.state("vocab:3", "vocab.passage.1", 0.6, 3, 0, 1, 0, Instant.now())),
				key -> List.of(new ConfusedConcept("vocab:2", 1.0, 2), new ConfusedConcept("vocab:6", 0.8, 1),
						new ConfusedConcept("vocab:7", 0.7, 1), new ConfusedConcept("vocab:8", 0.05, 1)));
		List<Candidate> picked = DistractorSelector.pick(index, user, item("vocab:1"), Side.MEANING, 4, null, new Random(1));

		assertThat(picked).hasSize(4);
		assertThat(picked.get(0).conceptKey()).isEqualTo("vocab:2");
		assertThat(picked.get(1).conceptKey()).isEqualTo("vocab:6");
		assertThat(picked.stream().filter(c -> c.tier() == Tier.CONFUSED)).hasSize(2);
		assertThat(picked.get(2).conceptKey()).isEqualTo("vocab:3"); // answered wrong before, same passage
		assertThat(picked.get(2).tier()).isEqualTo(Tier.WEAK_SIBLING);
	}

	@Test
	void neverTheAnswer_aRepeatOfItsTerm_orASynonym() {
		for (long seed = 1; seed <= 20; seed++) {
			List<Candidate> picked = DistractorSelector.pick(index, UserContext.empty(), item("vocab:4"), Side.TERM, 4, null,
					new Random(seed));
			assertThat(picked).hasSize(4).extracting(Candidate::conceptKey).doesNotContain("vocab:4", "vocab:12", "vocab:10");
			assertThat(picked).extracting(c -> TextNorm.norm(c.text())).doesNotHaveDuplicates();

			List<Candidate> forAdopt = DistractorSelector.pick(index, UserContext.empty(), item("vocab:1"), Side.TERM, 4,
					null, new Random(seed));
			assertThat(forAdopt).extracting(Candidate::conceptKey).doesNotContain("vocab:11");
		}
	}

	@Test
	void conjunctionsSkipTheirOwnGroup_andGroupOptionsCarryNoConcept() {
		List<Candidate> picked = DistractorSelector.pick(index, UserContext.empty(), item("conj:101"), Side.TERM, 4, null,
				new Random(3));
		assertThat(picked).extracting(Candidate::conceptKey).doesNotContain("conj:102");

		List<Candidate> groups = DistractorSelector.pick(index, UserContext.empty(), item("conj:101"), Side.GROUP, 4, null,
				new Random(3));
		assertThat(groups).hasSize(4).allSatisfy(c -> assertThat(c.conceptKey()).isNull());
		assertThat(groups).extracting(Candidate::text).doesNotContain("ZITLIK");
	}

	@Test
	void otherSensesOfTheAnswerTermAreNotDistractors() {
		List<ConceptItem> modals = List.of(
				new ConceptItem("modal:1", "modal", 1, "modal.cat.1", 1, 1, "HABIT", "would", "eskiden yapardı (eylem)", null),
				new ConceptItem("modal:2", "modal", 2, "modal.cat.2", 2, 2, "FUTURE IN PAST", "would", "-eceğini düşünürdü", null),
				new ConceptItem("modal:3", "modal", 3, "modal.cat.1", 1, 3, "HABIT", "used to", "eskiden yapardı (süreç)", null),
				new ConceptItem("modal:4", "modal", 4, "modal.cat.3", 3, 4, "ABILITY", "can", "-ebilir (yetenek)", null),
				new ConceptItem("modal:5", "modal", 5, "modal.cat.4", 4, 5, "ADVICE", "should", "-meli (tavsiye)", null),
				new ConceptItem("modal:6", "modal", 6, "modal.cat.5", 5, 6, "OBLIGATION", "must", "-mek zorunda", null),
				new ConceptItem("modal:7", "modal", 7, "modal.cat.6", 6, 7, "PERMISSION", "may", "izin istemek", null));
		Snapshot idx = Fixtures.snapshot(modals, List.of(), List.of());
		for (long seed = 1; seed <= 10; seed++) {
			List<Candidate> picked = DistractorSelector.pick(idx, UserContext.empty(), idx.byConceptKey().get("modal:2"),
					Side.MEANING, 4, null, new Random(seed));
			assertThat(picked).extracting(Candidate::text).doesNotContain("eskiden yapardı (süreç)", "eskiden yapardı (eylem)");
		}
	}

	@Test
	void deterministicPerSeed_andTinyPoolsReturnFewer() {
		List<Candidate> a = DistractorSelector.pick(index, UserContext.empty(), item("vocab:5"), Side.MEANING, 4, null,
				new Random(9));
		List<Candidate> b = DistractorSelector.pick(index, UserContext.empty(), item("vocab:5"), Side.MEANING, 4, null,
				new Random(9));
		assertThat(a).isEqualTo(b);

		Snapshot tiny = Fixtures.snapshot(Fixtures.vocabulary().subList(0, 3), List.of(), List.of());
		assertThat(DistractorSelector.pick(tiny, UserContext.empty(), tiny.byConceptKey().get("vocab:1"), Side.MEANING, 4,
				null, new Random(1))).hasSizeLessThan(4);
	}
}
