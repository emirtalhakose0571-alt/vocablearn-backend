package com.vocablearn.analysis;

import com.vocablearn.core.learning.ConceptKeys;
import com.vocablearn.core.learning.SkillKeys;
import com.vocablearn.exercise.event.ConceptRef;
import com.vocablearn.exercise.event.ExerciseAnsweredEvent;
import com.vocablearn.exercise.event.ItemOutcome;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Aşama 2: turns every answer the exercise module reports into error
 * analysis. For each graded item it
 * <ol>
 *   <li>appends a row to {@code answer_log};</li>
 *   <li>updates the expected concept's weakness and spaced-repetition state;</li>
 *   <li>updates every tested skill and its ancestors (the roll-up), and, for
 *       a wrong answer, the picked concept's skill at half weight;</li>
 *   <li>for a wrong answer with a picked concept, records the confusion pair
 *       and gives the picked concept a half-weight wrong observation.</li>
 * </ol>
 * Runs synchronously inside the submit transaction, so the analysis is
 * always consistent with the stored attempt.
 */
@Component
@AnalysisModule
@RequiredArgsConstructor
public class AnswerAnalyzer {

	private final AnswerLogRepository answerLogRepository;
	private final UserSkillStateRepository skillStateRepository;
	private final UserConceptStateRepository conceptStateRepository;
	private final UserConfusionRepository confusionRepository;
	private final UserAnswerLock userAnswerLock;

	@EventListener
	public void onExerciseAnswered(ExerciseAnsweredEvent event) {
		// Serialise analysis per user so overlapping submits neither collide on
		// the unique keys of new state rows nor lose updates on existing ones.
		userAnswerLock.lock(event.userId());
		Instant now = event.answeredAt() != null ? event.answeredAt() : Instant.now();
		for (ItemOutcome outcome : event.outcomes()) {
			analyse(event, outcome, now);
		}
	}

	private void analyse(ExerciseAnsweredEvent event, ItemOutcome outcome, Instant now) {
		Long userId = event.userId();
		boolean wrong = !outcome.correct();
		ConceptRef chosen = pickedInstead(outcome);

		log(event, outcome, chosen, now);

		if (outcome.concept() != null) {
			UserConceptState concept = concept(userId, outcome.concept(), now);
			concept.observe(now, WeaknessParams.GAMMA_CONCEPT, 1.0, wrong);
			concept.schedule(now, outcome.correct());
			conceptStateRepository.save(concept);
		}

		Map<String, Double> skillWeights = new LinkedHashMap<>();
		for (String skill : outcome.skillKeys()) {
			addWithAncestors(skillWeights, skill, 1.0);
		}
		if (chosen != null && !sameSkillAsExpected(outcome, chosen)) {
			addWithAncestors(skillWeights, chosen.skillKey(), WeaknessParams.COLLATERAL_WEIGHT);
		}
		skillWeights.forEach((skillKey, weight) -> {
			UserSkillState skill = skill(userId, skillKey, now);
			skill.observe(now, WeaknessParams.GAMMA_SKILL, weight, wrong);
			skillStateRepository.save(skill);
		});

		if (chosen != null) {
			UserConceptState picked = concept(userId, chosen, now);
			picked.observe(now, WeaknessParams.GAMMA_CONCEPT, WeaknessParams.COLLATERAL_WEIGHT, true);
			picked.pullReviewForward(now);
			conceptStateRepository.save(picked);

			if (outcome.concept() != null) {
				UserConfusion confusion = confusionRepository
						.findByUserIdAndExpectedKeyAndChosenKey(userId, outcome.concept().conceptKey(), chosen.conceptKey())
						.orElseGet(() -> newConfusion(userId, outcome.concept().conceptKey(), chosen.conceptKey(), now));
				confusion.hit(now);
				confusionRepository.save(confusion);
			}
		}
	}

	/** The concept picked instead of the right one, or {@code null} (correct answer, unknown, or same concept). */
	private static ConceptRef pickedInstead(ItemOutcome outcome) {
		ConceptRef chosen = outcome.correct() ? null : outcome.chosen();
		if (chosen != null && outcome.concept() != null && chosen.conceptKey().equals(outcome.concept().conceptKey())) {
			return null;
		}
		return chosen;
	}

	/**
	 * The picked concept lives under the expected concept's own skill, but the
	 * producer did not blame that skill (e.g. right tense, wrong voice): the
	 * collateral update would penalise a skill the user actually got right.
	 */
	private static boolean sameSkillAsExpected(ItemOutcome outcome, ConceptRef chosen) {
		return outcome.concept() != null
				&& chosen.skillKey().equals(outcome.concept().skillKey())
				&& !outcome.skillKeys().contains(chosen.skillKey());
	}

	/** Leaf and ancestors get {@code weight}; a key reached twice keeps the larger weight. */
	private static void addWithAncestors(Map<String, Double> weights, String skillKey, double weight) {
		weights.merge(skillKey, weight, Math::max);
		for (String ancestor : SkillKeys.ancestors(skillKey)) {
			weights.merge(ancestor, weight, Math::max);
		}
	}

	private void log(ExerciseAnsweredEvent event, ItemOutcome outcome, ConceptRef chosen, Instant now) {
		AnswerLog entry = new AnswerLog();
		entry.setUserId(event.userId());
		entry.setAnsweredAt(now);
		entry.setSource(event.source().name());
		entry.setExerciseType(event.exerciseType() != null ? event.exerciseType().name() : null);
		entry.setItemRef(outcome.itemRef());
		entry.setSkillKeys(truncate(String.join(",", outcome.skillKeys())));
		entry.setConceptKey(outcome.concept() != null ? outcome.concept().conceptKey() : null);
		entry.setCorrect(outcome.correct());
		entry.setChosenConceptKey(chosen != null ? chosen.conceptKey() : null);
		entry.setAnswerText(truncate(outcome.answerText()));
		answerLogRepository.save(entry);
	}

	private UserConceptState concept(Long userId, ConceptRef ref, Instant now) {
		return conceptStateRepository.findByUserIdAndConceptKey(userId, ref.conceptKey()).orElseGet(() -> {
			UserConceptState created = new UserConceptState();
			created.setUserId(userId);
			created.setConceptKey(ref.conceptKey());
			created.setKind(ConceptKeys.kindOf(ref.conceptKey()));
			created.setSkillKey(ref.skillKey());
			created.setDecayedAt(now);
			return created;
		});
	}

	private UserSkillState skill(Long userId, String skillKey, Instant now) {
		return skillStateRepository.findByUserIdAndSkillKey(userId, skillKey).orElseGet(() -> {
			UserSkillState created = new UserSkillState();
			created.setUserId(userId);
			created.setSkillKey(skillKey);
			created.setDecayedAt(now);
			return created;
		});
	}

	private static UserConfusion newConfusion(Long userId, String expectedKey, String chosenKey, Instant now) {
		UserConfusion created = new UserConfusion();
		created.setUserId(userId);
		created.setExpectedKey(expectedKey);
		created.setChosenKey(chosenKey);
		created.setKind(ConceptKeys.kindOf(expectedKey));
		created.setDecayedAt(now);
		created.setLastAt(now);
		return created;
	}

	private static String truncate(String text) {
		return text == null || text.length() <= 255 ? text : text.substring(0, 255);
	}
}
