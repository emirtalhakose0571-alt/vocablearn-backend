package com.vocablearn.analysis;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Read side of the weakness model. This is the interface Aşama 3 (adaptive
 * selection, spaced repetition, distractor choice) is meant to call; all
 * scores are decayed to "now" on read.
 */
public interface WeaknessQueryService {

	record SkillWeakness(String skillKey, double weakness, double confidence, int attempts, Instant lastSeenAt) {
	}

	record ConceptWeakness(String conceptKey, String kind, String skillKey, double weakness, int attempts, Instant dueAt) {
	}

	record ConfusedConcept(String conceptKey, double strength, int count) {
	}

	record DueConcept(String conceptKey, String kind, String skillKey, Instant dueAt, double intervalDays, double ease,
			int reps, int lapses) {
	}

	record ConceptState(String conceptKey, String kind, String skillKey, double weakness, int attempts, int reps,
			int lapses, double intervalDays, Instant dueAt, Instant lastSeenAt) {
	}

	/** Every concept row of the user, including collateral-only rows (attempts == 0). One query; weakness decayed to now. */
	List<ConceptState> conceptStates(Long userId);

	/** Leaf skills ranked by current weakness; only skills with at least {@code minAttempts} answers. */
	List<SkillWeakness> topWeakSkills(Long userId, int n, int minAttempts);

	/** Current weakness for the given skills; never-seen skills get the prior (0.30). For weighted sampling. */
	Map<String, Double> skillWeights(Long userId, Collection<String> skillKeys);

	/** Weakest concepts, optionally restricted to a kind and/or a skill-key prefix (both nullable). */
	List<ConceptWeakness> weakConcepts(Long userId, String kind, String skillKeyPrefix, int n);

	/** Concepts this user mixes up with the given one (both directions), strongest first. For distractor choice. */
	List<ConfusedConcept> confusedConceptsFor(Long userId, String conceptKey, int n);

	/** Concepts whose review is due at {@code now}, most overdue first. */
	List<DueConcept> dueItems(Long userId, Instant now, int n);

	/** item refs answered since {@code since}, so selection can avoid immediate repeats. */
	Set<String> recentlySeenItemRefs(Long userId, Instant since);
}
