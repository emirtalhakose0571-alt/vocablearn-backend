package com.vocablearn.adaptive;

import com.vocablearn.adaptive.ContentIndex.ConceptItem;
import com.vocablearn.adaptive.ContentIndex.Snapshot;
import com.vocablearn.analysis.WeaknessQueryService.ConceptState;
import com.vocablearn.analysis.WeaknessQueryService.ConfusedConcept;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Picks the wrong options of a generated item. Requirement 3 of Aşama 3:
 * concepts the user previously confused with the answer come first (at most
 * {@link AdaptiveParams#MAX_CONFUSED}), then same-skill concepts the user got
 * wrong before, then look-alikes, then random ones. Every candidate must be
 * clearly wrong: different text and no shared Turkish meaning with the answer.
 */
public final class DistractorSelector {

	public enum Side { MEANING, TERM, MODAL_HEAD, GROUP }

	public enum Tier { CONFUSED, WEAK_SIBLING, SIMILAR, RANDOM }

	/** {@code conceptKey} is null for group options (picking a wrong group records no confusion). */
	public record Candidate(String conceptKey, String skillKey, String text, String meaning, Tier tier) {
	}

	private DistractorSelector() {
	}

	public static String textOf(ConceptItem c, Side side) {
		return switch (side) {
			case MEANING -> c.meaning() == null ? "" : c.meaning().trim();
			case TERM -> BlankMaker.cleanTerm(c.term());
			case MODAL_HEAD -> ModalPattern.head(c.term());
			case GROUP -> c.group();
		};
	}

	/**
	 * @param surface for cloze items the blanked text; candidates that would also fit it are rejected (may be null)
	 * @return up to {@code count} distractors; fewer means the template cannot be built
	 */
	public static List<Candidate> pick(Snapshot index, UserContext user, ConceptItem answer, Side side, int count,
			String surface, Random rng) {
		Selection sel = new Selection(answer, side, surface, count, index);

		if (side == Side.GROUP) {
			for (ConfusedConcept cc : user.confusers(answer.conceptKey())) {
				ConceptItem c = index.byConceptKey().get(cc.conceptKey());
				if (c != null && c.kind().equals(answer.kind()) && cc.strength() >= AdaptiveParams.MIN_CONFUSION_STRENGTH
						&& sel.confusedCount < AdaptiveParams.MAX_CONFUSED && sel.tryAddGroup(c.group(), Tier.CONFUSED)) {
					sel.confusedCount++;
				}
			}
			for (String g : WeightedSampler.shuffled(index.groups(answer.kind()), rng)) {
				sel.tryAddGroup(g, Tier.RANDOM);
			}
			return sel.out;
		}

		// Tier 1: personal confusers.
		for (ConfusedConcept cc : user.confusers(answer.conceptKey())) {
			if (sel.confusedCount >= AdaptiveParams.MAX_CONFUSED || sel.full()) {
				break;
			}
			ConceptItem c = index.byConceptKey().get(cc.conceptKey());
			if (c != null && c.kind().equals(answer.kind()) && cc.strength() >= AdaptiveParams.MIN_CONFUSION_STRENGTH
					&& sel.tryAdd(c, Tier.CONFUSED)) {
				sel.confusedCount++;
			}
		}

		List<ConceptItem> sameKind = index.ofKind(answer.kind());
		// Tier 2: same-skill concepts the user got wrong before.
		List<ConceptItem> weakSiblings = new ArrayList<>();
		for (ConceptItem c : index.conceptsBySkill().getOrDefault(answer.skillKey(), List.of())) {
			ConceptState s = user.state(c.conceptKey());
			if (s != null && s.attempts() > 0 && s.weakness() >= AdaptiveParams.PRIOR) {
				weakSiblings.add(c);
			}
		}
		weakSiblings.sort(Comparator.comparingDouble((ConceptItem c) -> -user.weakness(c.conceptKey()))
				.thenComparing(ConceptItem::conceptKey));
		for (ConceptItem c : weakSiblings) {
			if (sel.out.size() >= Math.min(3, count)) {
				break;
			}
			sel.tryAdd(c, Tier.WEAK_SIBLING);
		}

		// Tier 3: look-alikes (same part of speech, similar spelling), same skill first.
		if (!sel.full()) {
			String answerNorm = TextNorm.norm(BlankMaker.cleanTerm(answer.term()));
			boolean answerVerb = TextNorm.isVerbGloss(answer.meaning());
			boolean vocab = "vocab".equals(answer.kind());
			record Scored(ConceptItem c, boolean sameSkill, double score) {
			}
			List<Scored> scored = new ArrayList<>();
			for (ConceptItem c : sameKind) {
				double score = rng.nextDouble();
				if (vocab) {
					String n = TextNorm.norm(BlankMaker.cleanTerm(c.term()));
					score += 2 * (TextNorm.isVerbGloss(c.meaning()) == answerVerb ? 1 : 0);
					score += (TextNorm.commonPrefix(n, answerNorm) >= 3 || TextNorm.editDistance(n, answerNorm, 2) <= 2) ? 1 : 0;
				}
				scored.add(new Scored(c, c.skillKey().equals(answer.skillKey()), score));
			}
			scored.sort(Comparator.comparing((Scored s) -> !s.sameSkill()).thenComparing(s -> -s.score()));
			// Only the best few look-alikes; the rest is random so options vary between sessions.
			int similarLimit = count;
			for (Scored s : scored) {
				if (sel.full() || similarLimit == 0) {
					break;
				}
				if (sel.tryAdd(s.c(), Tier.SIMILAR)) {
					similarLimit--;
				}
			}
		}

		// Tier 4: anything of the same kind.
		for (ConceptItem c : WeightedSampler.shuffled(sameKind, rng)) {
			if (sel.full()) {
				break;
			}
			sel.tryAdd(c, Tier.RANDOM);
		}
		return sel.out;
	}

	private static final class Selection {
		final ConceptItem answer;
		final Side side;
		final String surface;
		final int count;
		final String answerText;
		final String answerTermNorm;
		final Set<String> texts = new HashSet<>();
		final Set<String> termNorms = new HashSet<>();
		final List<String> meanings = new ArrayList<>();
		final Set<String> forbiddenGroups = new LinkedHashSet<>();
		/** Every meaning of every entry with this term (a term can have several senses, e.g. "would"). */
		final Map<String, List<String>> sensesByTerm = new HashMap<>();
		final List<Candidate> out = new ArrayList<>();
		int confusedCount;

		Selection(ConceptItem answer, Side side, String surface, int count, Snapshot index) {
			this.answer = answer;
			this.side = side;
			this.surface = surface;
			this.count = count;
			this.answerText = textOf(answer, side);
			this.answerTermNorm = TextNorm.norm(BlankMaker.cleanTerm(answer.term()));
			texts.add(TextNorm.norm(answerText));
			termNorms.add(answerTermNorm);
			meanings.add(answer.meaning());
			for (ConceptItem c : index.ofKind(answer.kind())) {
				sensesByTerm.computeIfAbsent(TextNorm.norm(BlankMaker.cleanTerm(c.term())), k -> new ArrayList<>())
						.add(c.meaning());
			}
			for (String sense : sensesByTerm.getOrDefault(answerTermNorm, List.of())) {
				if (sense != null && !meanings.contains(sense)) {
					meanings.add(sense);
				}
			}
			if (side == Side.GROUP) {
				for (ConceptItem c : index.ofKind(answer.kind())) {
					if (TextNorm.norm(BlankMaker.cleanTerm(c.term())).equals(answerTermNorm)) {
						forbiddenGroups.add(TextNorm.norm(c.group()));
					}
				}
			}
		}

		boolean full() {
			return out.size() >= count;
		}

		boolean tryAdd(ConceptItem c, Tier tier) {
			if (full() || c.conceptKey().equals(answer.conceptKey())) {
				return false;
			}
			if (!"vocab".equals(answer.kind())) {
				// Conjunctions / modals: a same-category entry is a synonym (same function, same syntax),
				// and outside the user's own confusions a same-group entry can be too ("though" / "even though").
				if (c.skillKey().equals(answer.skillKey())) {
					return false;
				}
				if (tier != Tier.CONFUSED && TextNorm.norm(c.group()).equals(TextNorm.norm(answer.group()))) {
					return false;
				}
			}
			String text = textOf(c, side);
			String norm = TextNorm.norm(text);
			String termNorm = TextNorm.norm(BlankMaker.cleanTerm(c.term()));
			if (norm.isEmpty() || texts.contains(norm) || termNorms.contains(termNorm)) {
				return false;
			}
			for (String m : meanings) {
				if (TextNorm.glossesOverlap(m, c.meaning())) {
					return false; // a synonym would be a second correct answer
				}
				// ...and so would a candidate term that has the answer's meaning as one of its other senses.
				for (String sense : sensesByTerm.getOrDefault(termNorm, List.of())) {
					if (TextNorm.glossesOverlap(m, sense)) {
						return false;
					}
				}
			}
			if (side == Side.MODAL_HEAD && surface != null && ModalPattern.fits(c.term(), surface)) {
				return false;
			}
			if (side == Side.TERM && surface != null
					&& BlankMaker.blank(surface, c.term()).filter(z -> z.text().equals(BlankMaker.BLANK)).isPresent()) {
				return false; // its inflected form is exactly the hidden word
			}
			texts.add(norm);
			termNorms.add(termNorm);
			meanings.add(c.meaning());
			out.add(new Candidate(c.conceptKey(), c.skillKey(), text, c.meaning(), tier));
			return true;
		}

		boolean tryAddGroup(String group, Tier tier) {
			String norm = TextNorm.norm(group);
			if (full() || norm.isEmpty() || texts.contains(norm) || forbiddenGroups.contains(norm)) {
				return false;
			}
			texts.add(norm);
			out.add(new Candidate(null, null, group, null, tier));
			return true;
		}
	}
}
